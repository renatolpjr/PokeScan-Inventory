package br.com.pokescan.inventory.data.inventory.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import br.com.pokescan.inventory.domain.inventory.BatchWorkScheduler
import br.com.pokescan.inventory.domain.inventory.BatchWorkState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkManagerBatchScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : BatchWorkScheduler {

    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    override suspend fun enqueueBatch(batchId: String) {
        val request = buildRequest(batchId)
        workManager.enqueueUniqueWork(
            uniqueWorkName(batchId),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override suspend fun pauseBatch(batchId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(batchId))
    }

    override suspend fun resumeBatch(batchId: String) {
        val request = buildRequest(batchId)
        workManager.enqueueUniqueWork(
            uniqueWorkName(batchId),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override fun observeBatchWork(batchId: String): Flow<BatchWorkState> {
        return workManager.getWorkInfosForUniqueWorkFlow(uniqueWorkName(batchId)).map { infos ->
            val info = infos.firstOrNull()
            val progress = info?.progress
            BatchWorkState(
                stateName = info?.state?.name ?: WorkInfo.State.ENQUEUED.name,
                processedByWorker = progress?.getInt(BatchScanWorker.KEY_PROGRESS_PROCESSED, 0) ?: 0,
                totalByWorker = progress?.getInt(BatchScanWorker.KEY_PROGRESS_TOTAL, 0) ?: 0,
                failedByWorker = progress?.getInt(BatchScanWorker.KEY_PROGRESS_FAILED, 0) ?: 0,
                currentItem = progress?.getString(BatchScanWorker.KEY_PROGRESS_CURRENT_ITEM),
            )
        }
    }

    private fun buildRequest(batchId: String) = OneTimeWorkRequestBuilder<BatchScanWorker>()
        .setInputData(workDataOf(BatchScanWorker.KEY_BATCH_ID to batchId))
        .setConstraints(
            Constraints.Builder()
                .setRequiresStorageNotLow(true)
                .build(),
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()

    private fun uniqueWorkName(batchId: String): String = "batch_scan_$batchId"
}
