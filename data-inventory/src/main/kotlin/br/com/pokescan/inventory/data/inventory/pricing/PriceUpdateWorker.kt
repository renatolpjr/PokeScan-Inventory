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
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val force = inputData.getBoolean(KEY_FORCE, false)
        val done = mutableSetOf<Pair<String, String>>()
        var failures = 0

        // Reconsulta a cada volta: cartas reconhecidas enquanto o worker roda também entram.
        while (true) {
            val pending = itemDao.listAll()
                .filter { it.tcgdexId.isNotBlank() && it.tcgdexId != UNIDENTIFIED_ID }
                .map { it.tcgdexId to it.languageCode.lowercase() }
                .distinct()
                .filterNot { it in done }
                .filter { (id, lang) -> force || repository.needsUpdate(id, lang, MAX_AGE_MS) }
            if (pending.isEmpty()) break

            for ((index, key) in pending.withIndex()) {
                setProgress(workDataOf(PROGRESS_DONE to done.size, PROGRESS_TOTAL to done.size + pending.size - index))
                done += key
                try {
                    repository.refresh(key.first, key.second)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += 1
                    Log.w(DefaultMarketPriceRepository.TAG, "${key.first}: ${e.javaClass.simpleName}")
                }
            }
        }
        setProgress(workDataOf(PROGRESS_DONE to done.size, PROGRESS_TOTAL to done.size))
        return Result.success()
    }

    companion object {
        const val KEY_FORCE = "force"
        const val PROGRESS_DONE = "done"
        const val PROGRESS_TOTAL = "total"
        const val UNIQUE_WORK = "market_price_update"
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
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
            )
        }
}
