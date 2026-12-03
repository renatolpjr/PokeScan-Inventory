package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import br.com.pokescan.inventory.domain.recognition.CandidateCatalog
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import kotlinx.coroutines.flow.first
import javax.inject.Inject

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

    override suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate> {
        val resolvedSetId = resolveSetId(fields.setCode)
        val bySetAndNumber = resolvedSetId
            ?.let { setId ->
                fields.cardNumber?.let { number ->
                    catalogDao.findCardBySetAndLocalId(setId, normalizeNumber(number), language)
                }
            }
            ?.let { listOf(it.toCandidate()) }
            .orEmpty()

        if (bySetAndNumber.isNotEmpty()) return bySetAndNumber

        val requestedNumber = fields.cardNumber
        val bySet = resolvedSetId?.let { setId ->
            catalogDao.findCardsBySet(setId, language)
                .filter { card ->
                    when {
                        requestedNumber.isNullOrBlank() -> true
                        else -> normalizeNumber(card.localId) == normalizeNumber(requestedNumber)
                    }
                }
                .map { it.toCandidate() }
        }.orEmpty()

        if (bySet.isNotEmpty()) return bySet.take(12)

        val byName = fields.cardName
            ?.takeIf { it.length >= 3 }
            ?.let { name ->
                catalogDao.searchCardsByName(language, name)
            }

        return byName?.first()?.map { it.toCandidate() }?.take(12).orEmpty()
    }

    private fun normalizeNumber(value: String): String =
        value.uppercase().replace(" ", "").replace("-", "")

    private fun br.com.pokescan.inventory.core.database.entity.CatalogCardEntity.toCandidate(): CatalogCardCandidate =
        CatalogCardCandidate(
            tcgdexId = id,
            name = name,
            localId = localId,
            setId = setId,
            imageBaseUrl = imageBase,
            rarity = rarity,
        )
}
