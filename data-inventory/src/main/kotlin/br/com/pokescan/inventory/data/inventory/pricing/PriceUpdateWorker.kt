package br.com.pokescan.inventory.data.inventory.pricing

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.data.inventory.work.BatchScanNotificationFactory
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceStatus
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atualiza os preços do MYP Cards das cartas do inventário (uma por carta+idioma, mesmo que
 * apareça em vários lotes). Sem token a API aceita 10 consultas por minuto, então um inventário
 * grande leva alguns minutos; o progresso aparece no Inventário.
 */
@HiltWorker
class PriceUpdateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val itemDao: ScannedCardItemDao,
    private val repository: DefaultMarketPriceRepository,
    private val notificationFactory: BatchScanNotificationFactory,
    private val logger: AppLogger,
    private val settingsDataStore: SettingsDataStore,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val force = inputData.getBoolean(KEY_FORCE, false)
        // Validade dos preços escolhida em Ajustes (padrão: 24 h).
        val maxAgeMs = settingsDataStore.priceMaxAgeHours.first() * HOUR_MS
        val done = mutableSetOf<Pair<String, String>>()
        var found = 0
        var notFound = 0
        var failures = 0
        var foregroundStarted = false

        // Reconsulta a cada volta: cartas reconhecidas enquanto o worker roda também entram.
        while (true) {
            val items = itemDao.listAll().filter { it.tcgdexId.isNotBlank() && it.tcgdexId != UNIDENTIFIED_ID }
            val names = items.associate { (it.tcgdexId to it.languageCode.lowercase()) to it.name }
            val pending = names.keys
                .filterNot { it in done }
                .filter { (id, lang) ->
                    force || repository.needsUpdate(id, lang, maxAgeMs) || repository.needsRarity(id)
                }
            if (pending.isEmpty()) break
            val total = done.size + pending.size
            if (!foregroundStarted) {
                promoteToForeground(0, total, null)
                foregroundStarted = true
            }

            for (key in pending) {
                val (id, lang) = key
                val name = names[key] ?: id
                setProgress(workDataOf(PROGRESS_DONE to done.size, PROGRESS_TOTAL to total, PROGRESS_CURRENT to name))
                promoteToForeground(done.size, total, name)
                done += key
                try {
                    if (repository.needsRarity(id)) repository.ensureRarity(id, lang)
                    if (force || repository.needsUpdate(id, lang, maxAgeMs)) {
                        when (repository.refresh(id, lang)?.status) {
                            MarketPriceStatus.FOUND -> found += 1
                            MarketPriceStatus.NOT_FOUND -> notFound += 1
                            else -> failures += 1
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += 1
                    Log.w(DefaultMarketPriceRepository.TAG, "$id: ${e.javaClass.simpleName}")
                    logger.log(LogLevel.ERRO, LogType.PRECO, name, "Erro inesperado: ${e.javaClass.simpleName}", e.message, id)
                }
            }
        }
        setProgress(workDataOf(PROGRESS_DONE to done.size, PROGRESS_TOTAL to done.size))
        if (done.isNotEmpty()) {
            logger.log(
                level = if (failures > 0) LogLevel.AVISO else LogLevel.INFO,
                type = LogType.PRECO,
                title = "Atualização de preços",
                message = "${done.size} carta(s): $found com preço, $notFound sem preço no MYP, $failures com falha",
            )
        }
        return Result.success()
    }

    /** Notificação com barra de progresso (sem ela o Android pode parar o worker em 10 min). */
    private suspend fun promoteToForeground(done: Int, total: Int, current: String?) {
        try {
            setForeground(notificationFactory.createPriceUpdate(done, total, current))
        } catch (e: IllegalStateException) {
            Log.w(DefaultMarketPriceRepository.TAG, "Sem foreground: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        const val KEY_FORCE = "force"
        const val PROGRESS_DONE = "done"
        const val PROGRESS_TOTAL = "total"
        const val PROGRESS_CURRENT = "current"
        const val UNIQUE_WORK = "market_price_update"
        const val HOUR_MS = 60L * 60 * 1000
    }
}

@Singleton
class WorkManagerPriceUpdateScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : PriceUpdateScheduler {

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override fun updateInventoryPrices(force: Boolean) {
        val request = OneTimeWorkRequestBuilder<PriceUpdateWorker>()
            .setInputData(workDataOf(PriceUpdateWorker.KEY_FORCE to force))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        // Pedido manual (force) recomeça; o automático não interrompe uma atualização em andamento
        // (ela já reconsulta o inventário até não sobrar carta pendente).
        workManager.enqueueUniqueWork(
            PriceUpdateWorker.UNIQUE_WORK,
            if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override fun observeState(): Flow<PriceUpdateState> =
        workManager.getWorkInfosForUniqueWorkFlow(PriceUpdateWorker.UNIQUE_WORK).map { infos ->
            val info = infos.firstOrNull { !it.state.isFinished } ?: return@map PriceUpdateState()
            PriceUpdateState(
                running = info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED,
                done = info.progress.getInt(PriceUpdateWorker.PROGRESS_DONE, 0),
                total = info.progress.getInt(PriceUpdateWorker.PROGRESS_TOTAL, 0),
                current = info.progress.getString(PriceUpdateWorker.PROGRESS_CURRENT),
            )
        }
}
