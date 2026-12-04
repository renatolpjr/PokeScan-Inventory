package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.SourceType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.UUID
import javax.inject.Inject

class EnqueueBatchUseCase @Inject constructor(
    private val repository: BatchQueueRepository,
    private val scheduler: BatchWorkScheduler,
    private val clockProvider: ClockProvider,
) {
    suspend fun execute(
        batchName: String,
        sourceType: SourceType,
        uris: List<String>,
    ): String {
        val now = clockProvider.now()
        val batchId = repository.createBatch(
            name = batchName,
            sourceType = sourceType,
            createdAt = now,
        )

        val entries = uris.mapIndexed { index, uri ->
            QueueEntryInput(batchId = batchId, uri = uri, orderIndex = index)
        }
        if (entries.isNotEmpty()) {
            repository.insertQueueEntries(entries, now)
            scheduler.enqueueBatch(batchId)
        }
        return batchId
    }
}

class AppendEntriesToBatchUseCase @Inject constructor(
    private val repository: BatchQueueRepository,
    private val scheduler: BatchWorkScheduler,
    private val clockProvider: ClockProvider,
) {
    suspend fun execute(batchId: String, uris: List<String>) {
        if (uris.isEmpty()) return
        val next = repository.getNextOrderIndex(batchId)
        val now = clockProvider.now()
        val entries = uris.mapIndexed { index, uri ->
            QueueEntryInput(
                batchId = batchId,
                uri = uri,
                orderIndex = next + index,
            )
        }
        repository.insertQueueEntries(entries, now)
        scheduler.enqueueBatch(batchId)
    }
}

class PauseBatchUseCase @Inject constructor(
    private val repository: BatchQueueRepository,
    private val scheduler: BatchWorkScheduler,
    private val clockProvider: ClockProvider,
) {
    suspend fun execute(batchId: String) {
        scheduler.pauseBatch(batchId)
        repository.resetProcessingToPending(batchId, clockProvider.now())
    }
}

class ResumeBatchUseCase @Inject constructor(
    private val repository: BatchQueueRepository,
    private val scheduler: BatchWorkScheduler,
) {
    suspend fun execute(batchId: String) {
        val recoverable = repository.getEntriesByStatuses(
            batchId = batchId,
            statuses = setOf(QueueStatus.PENDING, QueueStatus.FAILED),
        )
        if (recoverable.isNotEmpty()) {
            scheduler.resumeBatch(batchId)
        }
    }
}

class ObserveBatchProgressUseCase @Inject constructor(
    private val repository: BatchQueueRepository,
    private val scheduler: BatchWorkScheduler,
) {
    fun execute(batchId: String): Flow<BatchProgress> {
        return combine(
            repository.observeQueueStats(batchId),
            scheduler.observeBatchWork(batchId),
        ) { queue, work ->
            BatchProgress(
                total = queue.total,
                done = queue.done,
                failed = queue.failed,
                pending = queue.pending,
                processing = queue.processing,
                skipped = queue.skipped,
                workerState = work.stateName,
                currentItem = work.currentItem,
            )
        }
    }
}

interface RecognitionStage {
    suspend fun recognize(uri: String, batchId: String): StageRecognitionResult
}

data class StageRecognitionResult(
    val tcgdexId: String? = null,
    val confidenceScore: Int,
    val reviewStatus: ReviewStatus = ReviewStatus.UNIDENTIFIED,
    val topCandidateIds: List<String> = emptyList(),
    /** Idioma do catálogo em que a carta foi reconhecida (ex.: o impresso no rodapé). */
    val language: String? = null,
    /** Motivo quando não foi aprovada automaticamente (para sugerir o que fazer). */
    val diagnosis: RecognitionDiagnosis? = null,
    /** Número e total lidos no rodapé ("246", "208"), como impressos. */
    val printedNumber: String? = null,
    val printedTotal: String? = null,
    /** Raridade impressa no rodapé ("SAR"). */
    val printedRarity: String? = null,
)

class NoOpRecognitionStage @Inject constructor() : RecognitionStage {
    override suspend fun recognize(uri: String, batchId: String): StageRecognitionResult {
        return StageRecognitionResult(
            tcgdexId = null,
            confidenceScore = 0,
            reviewStatus = ReviewStatus.UNIDENTIFIED,
        )
    }
}

object BatchNaming {
    fun defaultName(sourceType: SourceType): String =
        "Lote ${sourceType.name.lowercase()}-${UUID.randomUUID().toString().take(8)}"
}
