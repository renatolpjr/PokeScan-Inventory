package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.CardNumberInput
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.ManualCardLookup
import br.com.pokescan.inventory.domain.inventory.SetSuggestion
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameData
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.domain.inventory.naming.LatinScript
import br.com.pokescan.inventory.domain.inventory.naming.SetNames
import br.com.pokescan.inventory.domain.recognition.CandidateCatalog
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import javax.inject.Inject

/**
 * Edição manual: a coleção pelo nome/sigla e a carta pelo número, no catálogo local.
 *
 * 1. Coleção escolhida na lista → as cartas dela com o número (todas as impressões).
 * 2. Texto livre em "Coleção" → coleções que batem com o texto e têm o número.
 * 3. Senão, a mesma busca do reconhecimento ([CandidateCatalog]): sigla+número, nome+número,
 *    número+total impresso e, em chinês, PokéWallet antes da TCGdex.
 */
class RoomManualCardLookup @Inject constructor(
    private val catalogDao: CatalogDao,
    private val candidateCatalog: CandidateCatalog,
    private val latinNames: LatinNameResolver = LatinNameResolver(LatinNameData.EMPTY),
) : ManualCardLookup {

    override suspend fun searchSets(query: String, language: String, limit: Int): List<SetSuggestion> {
        val text = query.trim()
        if (text.length < MIN_QUERY) return emptyList()
        return setsMatching(language, text, limit).map { it.toSuggestion() }
    }

    /**
     * Coleções pelo texto: o nome do catálogo (ideogramas em ja/zh) e também o nome em inglês
     * ("Cyber Judge" acha a SV5M japonesa), que é o que o item e a tela mostram.
     */
    private suspend fun setsMatching(language: String, text: String, limit: Int): List<CatalogSetEntity> {
        val porNome = catalogDao.searchSets(language, text, limit)
        val porNomeLatino = SetNames.idsMatching(text)
            .filter { id -> porNome.none { it.id == id } }
            .mapNotNull { id -> catalogDao.findSetInAllLanguages(id).firstOrNull { it.lang == language } }
        return (porNome + porNomeLatino).take(limit)
    }

    override suspend fun findCards(
        language: String,
        number: String,
        setId: String?,
        setText: String?,
        name: String?,
    ): List<CardMatch> {
        val (typedNumber, typedTotal) = CardNumberInput.parse(number) ?: return emptyList()
        val variants = localIdVariants(typedNumber)
        val sets = mutableMapOf<String, CatalogSetEntity?>()

        if (!setId.isNullOrBlank()) {
            return cardsInSet(setId, language, variants).map { it.toMatch(language, typedNumber, typedTotal, sets) }
        }

        val text = setText?.trim().orEmpty()
        if (text.length >= MIN_QUERY_FOR_FILTER) {
            val bySetText = setsMatching(language, text, MAX_SETS_FROM_TEXT)
                .flatMap { set -> cardsInSet(set.id, language, variants) }
            if (bySetText.isNotEmpty()) {
                // O texto da coleção costuma ser o que o reconhecimento gravou e pode estar errado
                // (Rabsca SV2P 079/071 no lugar da Excadrill SV5M 079/071): as cartas com o mesmo
                // número e o mesmo total impresso de outras coleções entram depois, como opção.
                val mesmoTotal = typedTotal?.trimStart('0')?.toIntOrNull()?.let { total ->
                    catalogDao.findCardsByLocalIdsAndPrintedTotal(variants, total, language)
                }.orEmpty()
                return (bySetText + mesmoTotal).distinctBy { it.id }.take(MAX_MATCHES)
                    .map { it.toMatch(language, typedNumber, typedTotal, sets) }
            }
        }

        val fields = OcrFields(
            setCode = text.takeIf { looksLikeSetCode(it) }?.uppercase(),
            cardNumber = typedNumber,
            cardTotal = typedTotal,
            cardName = name?.trim()?.takeIf { it.length >= 3 },
            languageCode = language,
        )
        val candidates = candidateCatalog.findCandidates(fields, language)
        if (candidates.isEmpty()) return emptyList()
        val entities = catalogDao.findCardsByIds(candidates.map { it.tcgdexId }, language).associateBy { it.id }
        return candidates.mapNotNull { entities[it.tcgdexId] }
            // Só o número digitado: descarta cartas de outro número que a busca por nome trouxe.
            .filter { normalize(it.localId) in variants }
            .take(MAX_MATCHES)
            .map { it.toMatch(language, typedNumber, typedTotal, sets) }
    }

    private suspend fun cardsInSet(setId: String, language: String, variants: List<String>): List<CatalogCardEntity> =
        catalogDao.findCardsBySet(setId, language).filter { normalize(it.localId) in variants }

    private suspend fun CatalogCardEntity.toMatch(
        language: String,
        typedNumber: String,
        typedTotal: String?,
        cache: MutableMap<String, CatalogSetEntity?>,
    ): CardMatch {
        val set = cache.getOrPut(setId) { catalogDao.findSetInAllLanguages(setId).firstOrNull { it.lang == language } }
        val code = set?.printedCode?.takeIf { it.isNotBlank() } ?: catalogDao.findPrintedCodeFromMap(setId)
        return CardMatch(
            tcgdexId = id,
            language = language,
            name = when {
                CatalogSources.isPokeWallet(id) -> CatalogSources.cleanPokeWalletName(name)
                !latinName.isNullOrBlank() -> latinName!!
                else -> latinNames.latinOrSelf(name)
            },
            originalName = name.takeIf { LatinScript.needsLatin(it) },
            setId = setId,
            setName = SetNames.latin(setId, set?.name ?: setName, latinNames),
            setCode = code?.uppercase(),
            fullNumber = fullNumber(localId, set?.printedTotal, typedNumber, typedTotal, CatalogSources.isPokeWallet(setId)),
            rarity = rarity,
            imageUrl = CatalogSources.lowResImage(imageBase),
        )
    }

    private fun CatalogSetEntity.toSuggestion() = SetSuggestion(
        id = id,
        language = lang,
        name = SetNames.latin(id, name, latinNames) ?: name,
        printedCode = printedCode,
        printedTotal = printedTotal,
    )

    internal companion object {
        const val MIN_QUERY = 3
        const val MIN_QUERY_FOR_FILTER = 2
        const val MAX_SETS_FROM_TEXT = 40
        const val MAX_MATCHES = 12

        /**
         * Numeração completa: pelo total impresso da coleção ("36" + 103 → "036/103"); sem ele (ex.:
         * coleções da PokéWallet), fica a que o usuário digitou com o total ("036/103"), senão o número.
         */
        fun fullNumber(
            localId: String,
            printedTotal: Int?,
            typedNumber: String,
            typedTotal: String?,
            pokeWallet: Boolean = false,
        ): String {
            val numeric = localId.all { it.isDigit() }
            // O número como o usuário digitou (com os zeros à esquerda), se for o mesmo da carta.
            val number = when {
                !numeric -> localId
                typedNumber.all { it.isDigit() } && typedNumber.trimStart('0') == localId.trimStart('0') &&
                    typedNumber.length >= localId.length -> typedNumber
                else -> localId
            }
            // PokéWallet: o total da coleção foi aprendido de uma leitura do rodapé e pode estar
            // errado (o OCR leu "071" como "070"); o total digitado pelo usuário vale mais.
            val typed = typedTotal?.trimStart('0')?.toIntOrNull()?.takeIf { it > 0 }
            if (pokeWallet && typed != null && numeric) {
                return CardIdentity.fullNumber(number, typed, padNumberToTotal = true)!!
            }
            if (printedTotal != null && printedTotal > 0 && numeric) {
                return CardIdentity.fullNumber(number, printedTotal, padNumberToTotal = pokeWallet)!!
            }
            if (typedTotal != null) return "$number/$typedTotal"
            return number
        }

        /** "CRI", "SV3a", "30THC", "CSV9.5C": curto, sem espaço e com letra. */
        fun looksLikeSetCode(text: String): Boolean =
            text.length in 2..8 && text.none { it.isWhitespace() } && text.any { it.isLetter() }

        fun normalize(value: String): String = value.uppercase().replace(" ", "").replace("-", "")

        /** "036" → {"36", "036", "0036"...}; números com letras (TG05) ficam como estão. */
        fun localIdVariants(number: String): List<String> {
            val n = normalize(number)
            if (!n.all { it.isDigit() }) return listOf(n)
            val bare = n.trimStart('0').ifEmpty { "0" }
            return listOf(bare, bare.padStart(2, '0'), bare.padStart(3, '0'), bare.padStart(4, '0')).distinct()
        }
    }
}
