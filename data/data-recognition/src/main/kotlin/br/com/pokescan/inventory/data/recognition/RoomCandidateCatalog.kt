package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import br.com.pokescan.inventory.domain.recognition.CandidateCatalog
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Busca candidatas no catálogo local (Room), da mais precisa para a mais ampla:
 * 1. sigla + número (aceita "041" e "41");
 * 2. sigla sem número: a coleção inteira (o desempate visual escolhe);
 * 3. nome + número (eras sem sigla impressa);
 * 4. número + total impresso (ex.: "65/103" → coleções com 103 cartas impressas);
 * 5. só o nome.
 */
class RoomCandidateCatalog @Inject constructor(
    private val catalogDao: CatalogDao,
    private val printedCodeResolver: PrintedCodeResolver,
) : CandidateCatalog {

    /** Mapa fixo do app primeiro; depois as siglas oficiais sincronizadas da TCGdex. */
    override suspend fun resolveSetId(printedCode: String?): String? {
        if (printedCode.isNullOrBlank()) return null
        return printedCodeResolver.resolve(printedCode)
            ?: catalogDao.findSetIdByPrintedCode(printedCode.trim().uppercase())
    }

    override suspend fun hasCatalog(language: String): Boolean = catalogDao.countCardsByLang(language) > 0

    override suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate> {
        val setId = resolveSetId(fields.setCode)
        val number = fields.cardNumber?.let(::normalizeNumber)?.takeIf { it.isNotBlank() }
        val numberVariants = number?.let(::localIdVariants).orEmpty()

        if (setId != null) {
            val setCards = catalogDao.findCardsBySet(setId, language)
            if (number != null) {
                val exact = setCards.filter { normalizeNumber(it.localId) in numberVariants }
                if (exact.isNotEmpty()) return exact.take(1).toCandidates(language)
            } else if (setCards.isNotEmpty()) {
                return setCards.take(MAX_SET_CANDIDATES).toCandidates(language)
            }
        }

        val name = fields.cardName?.trim()?.takeIf { it.length >= 3 }
        if (name != null && numberVariants.isNotEmpty()) {
            val byNameAndNumber = catalogDao.findCardsByNameAndLocalIds(language, name, numberVariants)
            if (byNameAndNumber.isNotEmpty()) return byNameAndNumber.take(MAX_CANDIDATES).toCandidates(language)
        }

        val total = fields.cardTotal?.trimStart('0')?.toIntOrNull()
        if (total != null && numberVariants.isNotEmpty()) {
            val byNumberAndTotal = catalogDao.findCardsByLocalIdsAndPrintedTotal(numberVariants, total, language)
            if (byNumberAndTotal.isNotEmpty()) return byNumberAndTotal.take(MAX_CANDIDATES).toCandidates(language)
        }

        if (name != null) {
            val byName = catalogDao.searchCardsByName(language, name).first()
            val sameNumber = byName.filter { normalizeNumber(it.localId) in numberVariants }
            return (sameNumber.ifEmpty { byName }).take(MAX_CANDIDATES).toCandidates(language)
        }
        return emptyList()
    }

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

        /** Coleção conhecida sem número lido: o desempate visual compara com até 40 cartas. */
        const val MAX_SET_CANDIDATES = 40
    }
}
