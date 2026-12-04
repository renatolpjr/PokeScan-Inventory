package br.com.pokescan.inventory.data.catalog

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.network.TcgdexApi
import br.com.pokescan.inventory.core.network.dto.SetDetalheDto
import br.com.pokescan.inventory.core.network.dto.SetResumoDto
import kotlinx.coroutines.CancellationException

/** Progresso da sincronização de um idioma: `done` de `total` coleções, a atual em `currentSet`. */
fun interface CatalogSyncProgress {
    suspend fun onProgress(done: Int, total: Int, currentSet: String?)
}

/**
 * Sincroniza o catálogo da TCGdex no Room.
 *
 * 1. `GET /sets`: registra todas as coleções do idioma (aparecem na tela mesmo antes das cartas).
 * 2. `GET /sets/{id}` por coleção: grava sigla oficial, total impresso, data e a lista de cartas.
 *    (A lista `/cards?set=` não informa a coleção de cada carta, por isso o detalhe.)
 */
class CatalogSyncManager(
    private val api: TcgdexApi,
    private val catalogDao: CatalogDao,
    /** Nome em letras latinas para nomes em japonês/chinês (null = já é latino). */
    private val latinName: (String) -> String? = { null },
) {
    /** Sincroniza todas as coleções do idioma. Retorna quantas falharam (as demais são gravadas). */
    suspend fun sync(language: String, progress: CatalogSyncProgress = CatalogSyncProgress { _, _, _ -> }): Int {
        val briefs = api.getSets(language)
        catalogDao.insertSetsIfAbsent(briefs.map { it.toEntity(language) })

        var failures = 0
        var consecutiveFailures = 0
        briefs.forEachIndexed { index, brief ->
            progress.onProgress(index, briefs.size, brief.name)
            try {
                syncSet(language, brief.id)
                consecutiveFailures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += 1
                consecutiveFailures += 1
                // Rede caiu (ex.: DNS): para este idioma e deixa para a retentativa do worker.
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) throw e
            }
        }
        progress.onProgress(briefs.size, briefs.size, null)
        return failures
    }

    /** Sincroniza (ou atualiza) uma única coleção. */
    suspend fun syncSet(language: String, setId: String) {
        val detail = api.getSetDetail(language, setId)
        val syncedAt = System.currentTimeMillis()
        catalogDao.upsertSets(listOf(detail.toEntity(language, syncedAt)))
        catalogDao.upsertCards(
            detail.cards.map { card ->
                CatalogCardEntity(
                    id = card.id,
                    lang = language,
                    localId = card.localId,
                    name = card.name,
                    setId = detail.id,
                    setName = detail.name,
                    imageBase = card.image,
                    syncedAt = syncedAt,
                    latinName = latinName(card.name),
                )
            },
        )
    }

    private fun SetResumoDto.toEntity(language: String) = CatalogSetEntity(
        id = id,
        lang = language,
        name = name,
        printedTotal = cardCount?.official,
        total = cardCount?.total,
        symbolUrl = symbol,
        logoUrl = logo,
        syncedAt = NEVER_SYNCED,
    )

    private fun SetDetalheDto.toEntity(language: String, syncedAt: Long) = CatalogSetEntity(
        id = id,
        lang = language,
        name = name,
        serieId = serie?.id,
        serieName = serie?.name,
        printedTotal = cardCount?.official,
        total = cardCount?.total,
        releaseDate = releaseDate,
        symbolUrl = symbol,
        logoUrl = logo,
        printedCode = abbreviation?.official?.uppercase(),
        syncedAt = syncedAt,
    )

    companion object {
        /** `syncedAt` de coleção só listada, cujas cartas ainda não foram baixadas. */
        const val NEVER_SYNCED = 0L
        private const val MAX_CONSECUTIVE_FAILURES = 5
    }
}
