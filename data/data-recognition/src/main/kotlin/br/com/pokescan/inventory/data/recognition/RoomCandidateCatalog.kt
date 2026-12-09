package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.recognition.CandidateCatalog
import br.com.pokescan.inventory.domain.recognition.CardNameMatch
import br.com.pokescan.inventory.domain.recognition.OcrDigitConfusion
import br.com.pokescan.inventory.domain.recognition.SetCodeMatcher
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Busca candidatas no catálogo local (Room), da mais precisa para a mais ampla:
 * 1. sigla + número (aceita "041" e "41");
 * 2. sigla sem número: a coleção inteira (o desempate visual escolhe);
 * 3. nome + número (eras sem sigla impressa);
 * 4. número + total impresso (ex.: "65/103" → coleções com 103 cartas impressas), aceitando
 *    um dígito do total trocado pelo OCR ("012/070" → também a coleção de 71);
 * 5. só o número nas coleções da PokéWallet (sem total impresso);
 * 6. só o nome.
 *
 * **Chinês:** primeiro tudo isso só nas coleções da PokéWallet (`pw-`), que cobrem o TCG da China
 * continental; a TCGdex (`zh-tw`) só entra se nada servir. Assim uma carta TCGdex de outra coleção
 * que por acaso tenha o mesmo número/total (Pikachu "20/30" → 大護符 SK 020/030) não ganha da
 * carta certa.
 */
class RoomCandidateCatalog @Inject constructor(
    private val catalogDao: CatalogDao,
    private val printedCodeResolver: PrintedCodeResolver,
) : CandidateCatalog {

    /** Mapa fixo do app primeiro; depois as siglas sincronizadas (TCGdex e PokéWallet). */
    override suspend fun resolveSetId(printedCode: String?): String? {
        if (printedCode.isNullOrBlank()) return null
        val code = printedCode.trim().uppercase()
        return printedCodeResolver.resolve(printedCode)
            ?: catalogDao.findSetIdByPrintedCode(code)
            ?: catalogDao.findSetIdByLoosePrintedCode(code.replace(".", "").replace(" ", ""))
    }

    /**
     * Sigla exata; fora do chinês, o id/sigla parecida ([resolveBySetIdOrSimilarCode]); em chinês, a coleção da PokéWallet de sigla mais parecida com a lida
     * ([SetCodeMatcher]) entre as que têm o número lido e cartas suficientes para o total lido.
     */
    override suspend fun resolveSetIdFor(fields: OcrFields, language: String): String? {
        val exact = resolveSetId(fields.setCode)
        if (!isChinese(language)) return exact ?: resolveBySetIdOrSimilarCode(fields, language) ?: (if (language == JAPANESE) japaneseSetByLooseCode(fields) else null)
        // Chinês: a sigla exata só vale se a coleção existe no catálogo chinês. Caso real: "30th C"
        // lido "30C" casava com "30C" (Celebração de 30 Anos em pt/en) e a carta chinesa ficava
        // sem candidatas.
        if (exact != null && catalogDao.findSetInAllLanguages(exact).any { it.lang == language }) return exact
        val code = fields.setCode?.takeIf { it.isNotBlank() } ?: return null
        val numberVariants = fields.cardNumber?.let(::normalizeNumber)?.takeIf { it.isNotBlank() }
            ?.let(::localIdVariants) ?: return null
        val sets = pokeWalletSetsWithNumber(language, numberVariants, readTotal(fields))
        return SetCodeMatcher.best(code, sets.mapNotNull { set -> set.printedCode?.let { set.id to it } })
    }

    /**
     * Japonês (e demais catálogos da TCGdex): o id da coleção é a sigla impressa, mas `printedCode`
     * vem vazio. Primeiro o id igual à sigla ("S12A" → S12a); senão a coleção de sigla mais parecida
     * entre as que têm o número lido, preferindo as de total impresso igual ao lido. Casos reais:
     * "M20 207/193" → M2a e "HSV6 108/101" (regulamentação grudada) → SV6.
     */
    private suspend fun resolveBySetIdOrSimilarCode(fields: OcrFields, language: String): String? {
        val code = fields.setCode?.trim()?.takeIf { it.isNotBlank() } ?: return null
        catalogDao.findSetIdIgnoringCase(language, code)?.let { return it }
        val numberVariants = fields.cardNumber?.let(::normalizeNumber)?.takeIf { it.isNotBlank() }
            ?.let(::localIdVariants) ?: return null
        val total = readTotal(fields)
        val sets = catalogDao.findSetsWithLocalIds(language, numberVariants)
        val sameTotal = sets.filter { total != null && it.printedTotal == total }
        val pool = sameTotal.ifEmpty { sets.filter { fitsTotal(it, total) } }
        return SetCodeMatcher.best(code, pool.map { set -> set.id to (set.printedCode?.takeIf(String::isNotBlank) ?: set.id) })
    }

    /**
     * Sigla japonesa torta ("SV20" de "SV2D"): a coleção de sigla mais parecida ([SetCodeMatcher])
     * entre as que têm o número lido (ou um "vizinho" dele).
     */
    private suspend fun japaneseSetByLooseCode(fields: OcrFields): String? {
        val code = fields.setCode?.takeIf { it.isNotBlank() } ?: return null
        val number = fields.cardNumber?.let(::normalizeNumber)?.takeIf { it.isNotBlank() } ?: return null
        val localIds = (localIdVariants(number) + OcrDigitConfusion.numberNeighbours(number).flatMap(::localIdVariants)).distinct()
        val setIds = catalogDao.findCardsByLocalIds(JAPANESE, localIds).map { it.setId }.distinct()
        return SetCodeMatcher.best(code, setIds.map { it to it })
    }

    override suspend fun hasCatalog(language: String): Boolean = catalogDao.countCardsByLang(language) > 0

    override suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate> {
        val setId = resolveSetIdFor(fields, language)
        if (isChinese(language)) {
            val pokeWallet = search(fields, language, setId, onlyPokeWallet = true)
            if (pokeWallet.isNotEmpty()) return pokeWallet.toCandidates(language)
        }
        return search(fields, language, setId, onlyPokeWallet = false).toCandidates(language)
    }

    private suspend fun search(
        fields: OcrFields,
        language: String,
        setId: String?,
        onlyPokeWallet: Boolean,
    ): List<CatalogCardEntity> {
        fun List<CatalogCardEntity>.scoped() = if (onlyPokeWallet) filter { CatalogSources.isPokeWallet(it.id) } else this

        val number = fields.cardNumber?.let(::normalizeNumber)?.takeIf { it.isNotBlank() }
        val numberVariants = number?.let(::localIdVariants).orEmpty()
        // Números com um dígito trocado pelo OCR ("17" de "117/106"): só junto com o nome lido.
        val similarNumberVariants = number?.let(OcrDigitConfusion::numberNeighbours).orEmpty()
            .flatMap(::localIdVariants).distinct()
        val name = fields.cardName?.trim()?.takeIf { it.length >= 3 }

        if (setId != null) {
            val setCards = catalogDao.findCardsBySet(setId, language).scoped()
            if (number != null) {
                val exact = setCards.filter { normalizeNumber(it.localId) in numberVariants }
                // A carta do número lido tem outro nome, e há na coleção uma com o nome lido e o
                // número a um dígito de distância (ホゲータ 017 × ナマケロ 117): as duas vão para o motor.
                if (name != null && exact.none { nameMatches(it, name) }) {
                    val byName = setCards.filter { nameMatches(it, name) && normalizeNumber(it.localId) in similarNumberVariants }
                    if (byName.isNotEmpty()) return (byName + exact).take(MAX_CANDIDATES)
                }
                if (exact.isNotEmpty()) return exact.take(1)
            } else if (setCards.isNotEmpty()) {
                return setCards.take(MAX_SET_CANDIDATES)
            }
        }

        if (name != null && numberVariants.isNotEmpty()) {
            // Nome comparado aqui e não no SQL: o OCR troca ゛/゜ (パ × バ) e põe sujeira em volta
            // ("のヨクパリス" × "ペパーのヨクバリス"). Número exato primeiro, depois o "vizinho".
            val byNumber = catalogDao.findCardsByLocalIds(language, (numberVariants + similarNumberVariants).distinct()).scoped()
                .filter { nameMatches(it, name) }
            val (exactNumber, similarNumber) = byNumber.partition { normalizeNumber(it.localId) in numberVariants }
            val byNameAndNumber = exactNumber.ifEmpty { similarNumber }
            if (byNameAndNumber.isNotEmpty()) return byNameAndNumber.take(MAX_CANDIDATES)
        }

        val total = readTotal(fields)
        if (total != null && numberVariants.isNotEmpty()) {
            // Total lido e os "vizinhos" com um dígito trocado pelo OCR (070 → 071, 078...): a
            // coleção certa entra mesmo com o "1" lido como "0"; as do total exato vêm primeiro e
            // o motor desempata (visual + desconto para o total só parecido).
            val totals = listOf(total) + OcrDigitConfusion.neighbours(total)
            val byTotal = totals.map { t -> catalogDao.findCardsByLocalIdsAndPrintedTotal(numberVariants, t, language).scoped() }
            val exactNumbers = byTotal.flatten()
            // Número com um dígito trocado: "017/106" também traz a 117/106; sem a carta exata no
            // total lido, também nos totais "vizinhos" ("088/079" → 083/078). Depois das exatas; o
            // motor desempata pelo nome e pela imagem e não aprova sozinho.
            val similarTotals = if (byTotal.first().isNotEmpty()) listOf(total) else totals
            val similarNumbers = if (similarNumberVariants.isEmpty()) {
                emptyList()
            } else {
                similarTotals.flatMap { t -> catalogDao.findCardsByLocalIdsAndPrintedTotal(similarNumberVariants, t, language).scoped() }
            }
            val byNumberAndTotal = (exactNumbers + similarNumbers).distinctBy { it.id }
            if (byNumberAndTotal.isNotEmpty()) return byNumberAndTotal.take(MAX_CANDIDATES)
        }

        // Coleções da PokéWallet não têm total impresso nem, às vezes, sigla legível: só o número,
        // nas coleções pw- deste idioma; a comparação visual desempata.
        if (setId == null && numberVariants.isNotEmpty()) {
            val pokeWallet = pokeWalletByNumber(language, numberVariants, total)
            if (pokeWallet.isNotEmpty()) return pokeWallet
        }

        if (name != null) {
            val byName = catalogDao.searchCardsByName(language, name).first().scoped()
            val sameNumber = byName.filter { normalizeNumber(it.localId) in numberVariants }
            return sameNumber.ifEmpty { byName }.take(MAX_CANDIDATES)
        }
        return emptyList()
    }

    /**
     * Cartas da PokéWallet com o número lido. Com o total impresso lido, descarta coleções com
     * menos cartas que ele (não teriam esse total) e prefere as de tamanho mais próximo.
     * Uma carta por coleção, até [MAX_CANDIDATES].
     */
    private suspend fun pokeWalletByNumber(language: String, localIds: List<String>, total: Int?): List<CatalogCardEntity> {
        val cards = catalogDao.findPokeWalletCardsByLocalIds(language, localIds)
        if (cards.isEmpty()) return emptyList()
        val sets = setsOf(cards, language)
        return cards
            .distinctBy { it.setId }
            .filter { card -> fitsTotal(sets[card.setId], total) }
            .sortedBy { card -> if (total == null) 0 else ((sets[card.setId]?.total ?: total) - total) }
            .take(MAX_CANDIDATES)
    }

    /** Coleções da PokéWallet do idioma que têm o número lido e cartas suficientes para o total. */
    private suspend fun pokeWalletSetsWithNumber(language: String, localIds: List<String>, total: Int?): List<CatalogSetEntity> {
        val cards = catalogDao.findPokeWalletCardsByLocalIds(language, localIds)
        return setsOf(cards, language).values.filterNotNull().filter { fitsTotal(it, total) }
    }

    private suspend fun setsOf(cards: List<CatalogCardEntity>, language: String): Map<String, CatalogSetEntity?> =
        cards.map { it.setId }.distinct().associateWith { setId ->
            catalogDao.findSetInAllLanguages(setId).firstOrNull { it.lang == language }
        }

    private fun fitsTotal(set: CatalogSetEntity?, total: Int?): Boolean =
        total == null || (set?.total ?: Int.MAX_VALUE) >= total

    private fun readTotal(fields: OcrFields): Int? = fields.cardTotal?.trimStart('0')?.toIntOrNull()

    private fun isChinese(language: String): Boolean = language.startsWith("zh")

    private fun nameMatches(card: CatalogCardEntity, read: String): Boolean =
        CardNameMatch.matches(card.name, read) || CardNameMatch.matches(card.latinName, read)

    private fun normalizeNumber(value: String): String =
        value.uppercase().replace(" ", "").replace("-", "")

    /** "041" → {"41", "041", "0041"}; números com letras (TG05, SV051) ficam como estão. */
    private fun localIdVariants(number: String): List<String> {
        if (!number.all { it.isDigit() }) return listOf(number)
        val bare = number.trimStart('0').ifEmpty { "0" }
        return listOf(bare, bare.padStart(2, '0'), bare.padStart(3, '0'), bare.padStart(4, '0')).distinct()
    }

    private suspend fun List<CatalogCardEntity>.toCandidates(language: String): List<CatalogCardCandidate> {
        val totals = mutableMapOf<String, Int?>()
        return map { card ->
            CatalogCardCandidate(
                tcgdexId = card.id,
                name = card.name,
                localId = card.localId,
                setId = card.setId,
                imageBaseUrl = card.imageBase,
                rarity = card.rarity,
                printedTotal = totals.getOrPut(card.setId) { catalogDao.findSetPrintedTotal(card.setId, language) },
            )
        }
    }

    private companion object {
        const val MAX_CANDIDATES = 12
        const val JAPANESE = "ja"

        /** Coleção conhecida sem número lido: o desempate visual compara com até 40 cartas. */
        const val MAX_SET_CANDIDATES = 40
    }
}
