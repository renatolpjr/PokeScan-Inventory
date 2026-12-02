package br.com.pokescan.inventory.data.inventory.queue

import androidx.room.withTransaction
import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.ScanQueueDao
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import br.com.pokescan.inventory.core.database.entity.ScanQueueEntryEntity
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.BatchQueueRepository
import br.com.pokescan.inventory.domain.inventory.QueueEntryInput
import br.com.pokescan.inventory.domain.inventory.QueueEntrySnapshot
import br.com.pokescan.inventory.domain.inventory.QueueStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

class RoomBatchQueueRepository @Inject constructor(
    private val database: PokeScanDatabase,
    private val batchDao: BatchDao,
    private val scanQueueDao: ScanQueueDao,
) : BatchQueueRepository {

    override suspend fun createBatch(name: String, sourceType: SourceType, createdAt: Long): String {
        val id = UUID.randomUUID().toString()
        batchDao.upsert(
            InventoryBatchEntity(
                id = id,
                name = name,
                status = BatchStatus.OPEN.name,
                sourceType = sourceType.name,
                totalItems = 0,
                reviewedItems = 0,
                createdAt = createdAt,
                updatedAt = createdAt,
            ),
        )
        return id
    }

    override suspend fun insertQueueEntries(entries: List<QueueEntryInput>, now: Long) {
        if (entries.isEmpty()) return
        database.withTransaction {
            scanQueueDao.upsert(
                entries.map {
                    ScanQueueEntryEntity(
                        id = UUID.randomUUID().toString(),
                        batchId = it.batchId,
                        uri = it.uri,
                        orderIndex = it.orderIndex,
                        status = QueueStatus.PENDING.name,
                        attempts = 0,
                        lastError = null,
                        createdAt = now,
                        updatedAt = now,
                    )
                },
            )
            val total = scanQueueDao.listByBatch(entries.first().batchId).size
            batchDao.updateTotalItems(entries.first().batchId, total)
        }
    }

    override suspend fun getNextOrderIndex(batchId: String): Int = scanQueueDao.getNextOrderIndex(batchId)

    override suspend fun getEntriesByStatuses(batchId: String, statuses: Set<QueueStatus>): List<QueueEntrySnapshot> {
        val list = when {
            statuses.contains(QueueStatus.PENDING) && statuses.contains(QueueStatus.FAILED) ->
                scanQueueDao.listByTwoStatuses(batchId, QueueStatus.PENDING.name, QueueStatus.FAILED.name)
            statuses.size == 1 ->
                scanQueueDao.listByTwoStatuses(batchId, statuses.first().name, "__NONE__")
            else ->
                scanQueueDao.listByBatch(batchId).filter { it.status in statuses.map { st -> st.name }.toSet() }
        }

        return list.map {
            QueueEntrySnapshot(
                id = it.id,
                batchId = it.batchId,
                uri = it.uri,
                orderIndex = it.orderIndex,
                status = QueueStatus.valueOf(it.status),
                attempts = it.attempts,
                lastError = it.lastError,
            )
        }
    }

    override suspend fun updateEntryStatus(
        entryId: String,
        status: QueueStatus,
        attempts: Int,
        lastError: String?,
        updatedAt: Long,
    ) {
        scanQueueDao.updateStatus(
            entryId = entryId,
            status = status.name,
            attempts = attempts,
            lastError = lastError,
            updatedAt = updatedAt,
        )
    }

    override suspend fun resetProcessingToPending(batchId: String, updatedAt: Long) {
        scanQueueDao.resetProcessingToPending(batchId, updatedAt)
    }

    override fun observeQueueStats(batchId: String): Flow<QueueStats> {
        return scanQueueDao.observeStats(batchId).map {
            QueueStats(
                total = it.total,
                pending = it.pending,
                processing = it.processing,
                done = it.done,
                failed = it.failed,
                skipped = it.skipped,
            )
        }
    }
}
