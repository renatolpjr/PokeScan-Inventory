package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.SourceType
import kotlinx.coroutines.flow.Flow

data class QueueEntryInput(
    val batchId: String,
    val uri: String,
    val orderIndex: Int,
)

data class QueueEntrySnapshot(
    val id: String,
    val batchId: String,
    val uri: String,
    val orderIndex: Int,
    val status: QueueStatus,
    val attempts: Int,
    val lastError: String?,
)

data class QueueStats(
    val total: Int,
    val pending: Int,
    val processing: Int,
    val done: Int,
    val failed: Int,
    val skipped: Int,
)

data class BatchWorkState(
    val stateName: String,
    val processedByWorker: Int,
    val totalByWorker: Int,
    val failedByWorker: Int,
    val currentItem: String?,
)

data class BatchProgress(
    val total: Int,
    val done: Int,
    val failed: Int,
    val pending: Int,
    val processing: Int,
    val skipped: Int,
    val workerState: String,
    val currentItem: String?,
)

interface BatchQueueRepository {
    suspend fun createBatch(name: String, sourceType: SourceType, createdAt: Long): String
    suspend fun insertQueueEntries(entries: List<QueueEntryInput>, now: Long)
    suspend fun getNextOrderIndex(batchId: String): Int
    suspend fun getEntriesByStatuses(batchId: String, statuses: Set<QueueStatus>): List<QueueEntrySnapshot>
    suspend fun updateEntryStatus(
        entryId: String,
        status: QueueStatus,
        attempts: Int,
        lastError: String?,
        updatedAt: Long,
    )
    suspend fun resetProcessingToPending(batchId: String, updatedAt: Long)
    fun observeQueueStats(batchId: String): Flow<QueueStats>
}

interface BatchWorkScheduler {
    suspend fun enqueueBatch(batchId: String)
    suspend fun pauseBatch(batchId: String)
    suspend fun resumeBatch(batchId: String)
    fun observeBatchWork(batchId: String): Flow<BatchWorkState>
}
