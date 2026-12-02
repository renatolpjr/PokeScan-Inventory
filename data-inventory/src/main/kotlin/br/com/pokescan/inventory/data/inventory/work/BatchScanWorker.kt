package br.com.pokescan.inventory.data.inventory.work

import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.BatchQueueRepository
import br.com.pokescan.inventory.domain.inventory.BuildSkuUseCase
import br.com.pokescan.inventory.domain.inventory.RecognitionStage
import br.com.pokescan.inventory.domain.inventory.UpsertScannedCardUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.UUID

@HiltWorker
class BatchScanWorker @AssistedInject constructor(
    @Assisted appContext: android.content.Context,
    @Assisted workerParams: WorkerParameters,
    private val queueRepository: BatchQueueRepository,
    private val upsertScannedCardUseCase: UpsertScannedCardUseCase,
    private val buildSkuUseCase: BuildSkuUseCase,
    private val recognitionStage: RecognitionStage,
    private val notificationFactory: BatchScanNotificationFactory,
    private val clockProvider: ClockProvider,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val batchId = inputData.getString(KEY_BATCH_ID) ?: return Result.failure()
        val pending = queueRepository.getEntriesByStatuses(
            batchId,
            statuses = setOf(QueueStatus.PENDING, QueueStatus.FAILED),
        )

        if (pending.isEmpty()) {
            return Result.success()
        }

        val total = pending.size
        var processed = 0
        var failed = 0
        setForeground(notificationFactory.create(progress = 0, total = total, failed = 0))

        pending.forEach { entry ->
            val nextAttempts = entry.attempts + 1
            queueRepository.updateEntryStatus(
                entryId = entry.id,
                status = QueueStatus.PROCESSING,
                attempts = nextAttempts,
                lastError = null,
                updatedAt = clockProvider.now(),
            )

            val result = runCatching {
                val stage = recognitionStage.recognize(entry.uri, batchId)
                val tcgdexId = stage.tcgdexId ?: "UNIDENTIFIED"
                val sku = buildSkuUseCase.execute(
                    tcgdexId = tcgdexId,
                    languageCode = "pt",
                    cardVersion = CardVersion.NORMAL,
                    condition = Condition.NM,
                    skuManuallyEdited = false,
                    currentSku = null,
                )
                upsertScannedCardUseCase.execute(
                    ScannedCardItem(
                        id = UUID.randomUUID().toString(),
                        batchId = batchId,
                        tcgdexId = tcgdexId,
                        sku = sku,
                        name = if (stage.tcgdexId == null) "Carta não identificada" else "Carta identificada",
                        cardVersion = CardVersion.NORMAL,
                        condition = Condition.NM,
                        stock = 1,
                        localPhotoUri = entry.uri,
                        confidenceScore = stage.confidenceScore,
                        reviewStatus = stage.reviewStatus,
                        createdAt = clockProvider.now(),
                        updatedAt = clockProvider.now(),
                    ),
                )
                if (stage.topCandidateIds.isNotEmpty()) {
                    upsertScannedCardUseCase.saveCandidates(batchId, sku, stage.topCandidateIds)
                }
            }

            if (result.isSuccess) {
                queueRepository.updateEntryStatus(
                    entryId = entry.id,
                    status = QueueStatus.DONE,
                    attempts = nextAttempts,
                    lastError = null,
                    updatedAt = clockProvider.now(),
                )
                processed += 1
            } else {
                failed += 1
                queueRepository.updateEntryStatus(
                    entryId = entry.id,
                    status = QueueStatus.FAILED,
                    attempts = nextAttempts,
                    lastError = result.exceptionOrNull()?.message,
                    updatedAt = clockProvider.now(),
                )
            }

            val current = processed + failed
            setProgress(
                workDataOf(
                    KEY_PROGRESS_PROCESSED to current,
                    KEY_PROGRESS_TOTAL to total,
                    KEY_PROGRESS_FAILED to failed,
                    KEY_PROGRESS_CURRENT_ITEM to entry.uri,
                ),
            )
            setForeground(notificationFactory.create(progress = current, total = total, failed = failed))
        }

        val hasRecoverable = queueRepository.getEntriesByStatuses(
            batchId,
            statuses = setOf(QueueStatus.FAILED),
        ).any { it.attempts < MAX_ATTEMPTS }

        return if (hasRecoverable) Result.retry() else Result.success()
    }

    companion object {
        const val KEY_BATCH_ID = "batch_id"
        const val KEY_PROGRESS_PROCESSED = "progress_processed"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_PROGRESS_FAILED = "progress_failed"
        const val KEY_PROGRESS_CURRENT_ITEM = "progress_current_item"
        const val MAX_ATTEMPTS = 3
    }
}
