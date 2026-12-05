package br.com.pokescan.inventory.data.inventory.naming

import android.util.Log
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.entity.ScannedCardItemEntity
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import br.com.pokescan.inventory.domain.inventory.logging.NoOpAppLogger
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.domain.inventory.naming.LatinScript
import br.com.pokescan.inventory.domain.inventory.naming.LatinSetNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Preenche os nomes latinos que faltam (banco v6):
 * 1. `catalog_cards.latinName` das cartas em japonês/chinês sincronizadas antes da v6 ("" = o nome
 *    já é latino, para não processar de novo);
 * 2. os itens do inventário: `name` latino e `originalName` com o impresso (regra de [ItemNames]);
 *    a coleção (`expansion`) também vira latina ([LatinSetNames]).
 *
 * Idempotente: roda na abertura do app e depois de cada sincronização do catálogo.
 */
@Singleton
class LatinNameBackfill @Inject constructor(
    private val catalogDao: CatalogDao,
    private val itemDao: ScannedCardItemDao,
    private val latinNames: LatinNameResolver,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val logger: AppLogger = NoOpAppLogger,
) {
    private val mutex = Mutex()

    data class Summary(val catalogCards: Int, val items: Int)

    suspend fun run(): Summary = mutex.withLock {
        withContext(ioDispatcher) {
            Summary(catalogCards = fillCatalog(), items = fillItems())
        }
    }

    /** Nunca lança: falha aqui não pode impedir a abertura do app nem a sincronização. */
    suspend fun runSafely() {
        try {
            val summary = run()
            if (summary.catalogCards + summary.items > 0) {
                Log.i(TAG, "Nomes latinos: ${summary.catalogCards} cartas do catálogo, ${summary.items} itens")
                logger.log(
                    LogLevel.INFO, LogType.SISTEMA, "Nomes latinos",
                    "Preenchidos: ${summary.catalogCards} cartas do catálogo e ${summary.items} itens do inventário",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao preencher nomes latinos: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun fillCatalog(): Int {
        var total = 0
        while (true) {
            val batch = catalogDao.findCardsWithoutLatinName(LatinScript.IDEOGRAPHIC_LANGUAGES.toList(), BATCH)
            if (batch.isEmpty()) return total
            batch.forEach { card ->
                val latin = if (CatalogSources.isPokeWallet(card.id)) null else latinNames.resolve(card.name)?.value
                catalogDao.updateLatinName(card.id, card.lang, latin.orEmpty())
            }
            total += batch.count { LatinScript.needsLatin(it.name) }
            if (batch.size < BATCH) return total
        }
    }

    private suspend fun fillItems(): Int {
        var changed = 0
        for (entity in itemDao.listAll()) {
            val cards = catalogDao.findCardInAllLanguages(entity.tcgdexId)
            val card = cards.firstOrNull { it.lang == entity.languageCode } ?: cards.firstOrNull()
            val catalogLatin = when {
                card == null -> null
                CatalogSources.isPokeWallet(card.id) -> CatalogSources.cleanPokeWalletName(card.name)
                else -> card.latinName?.takeIf(String::isNotBlank)
            }
            val normalized = ItemNames.normalize(entity.toNameOnlyItem(), card?.name, catalogLatin, latinNames)
            if (normalized.name != entity.name || normalized.originalName != entity.originalName) {
                itemDao.updateNames(entity.id, normalized.name, normalized.originalName)
                changed++
            }
            if (LatinScript.needsLatin(entity.expansion)) {
                val expansion = LatinSetNames.of(card?.setId, entity.expansion, latinNames)
                if (expansion != entity.expansion) {
                    itemDao.updateExpansion(entity.id, expansion)
                    changed++
                }
            }
        }
        return changed
    }

    /** Só o que a regra de nomes usa. */
    private fun ScannedCardItemEntity.toNameOnlyItem() = ScannedCardItem(
        id = id,
        batchId = batchId,
        tcgdexId = tcgdexId,
        sku = sku,
        name = name,
        languageCode = languageCode,
        createdAt = createdAt,
        updatedAt = updatedAt,
        originalName = originalName,
    )

    private companion object {
        const val TAG = "PokeScanNames"
        const val BATCH = 500
    }
}
