package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.SourceType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BatchQueueUseCasesTest {
    @Test
    fun `enqueue batch cria lote, entradas e dispara scheduler`() = runTest {
        val repo = FakeBatchQueueRepository()
        val scheduler = FakeBatchWorkScheduler()
        val useCase = EnqueueBatchUseCase(repo, scheduler, ClockProvider { 123L })

        val batchId = useCase.execute(
            batchName = "Lote câmera",
            sourceType = SourceType.CAMERA,
            uris = listOf("content://1", "content://2"),
        )

        assertThat(batchId).isEqualTo("batch-1")
        assertThat(repo.createdBatches).hasSize(1)
        assertThat(repo.insertedEntries.map { it.orderIndex }).containsExactly(0, 1).inOrder()
        assertThat(scheduler.enqueued).containsExactly("batch-1")
    }

    @Test
    fun `append preserva ordem a partir do proximo indice`() = runTest {
        val repo = FakeBatchQueueRepository(nextOrderIndex = 4)
        val scheduler = FakeBatchWorkScheduler()
        val useCase = AppendEntriesToBatchUseCase(repo, scheduler, ClockProvider { 456L })

        useCase.execute("b-9", listOf("a", "b"))

        assertThat(repo.insertedEntries.map { it.orderIndex }).containsExactly(4, 5).inOrder()
        assertThat(scheduler.enqueued).containsExactly("b-9")
    }

    @Test
    fun `resume so dispara quando ha pendentes ou falhas`() = runTest {
        val repo = FakeBatchQueueRepository(
            recoverable = listOf(
                QueueEntrySnapshot("1", "b", "u", 0, QueueStatus.PENDING, 0, null),
            ),
        )
        val scheduler = FakeBatchWorkScheduler()
        val useCase = ResumeBatchUseCase(repo, scheduler)

        useCase.execute("b")

        assertThat(scheduler.resumed).containsExactly("b")
    }

    @Test
    fun `observe progress combina fila e worker`() = runTest {
        val repo = FakeBatchQueueRepository()
        val scheduler = FakeBatchWorkScheduler()
        repo.queueStats.value = QueueStats(10, 3, 1, 5, 1, 0)
        scheduler.workState.value = BatchWorkState("RUNNING", 6, 10, 1, "item-6")

        val useCase = ObserveBatchProgressUseCase(repo, scheduler)
        val progress = useCase.execute("b").first()

        assertThat(progress.total).isEqualTo(10)
        assertThat(progress.done).isEqualTo(5)
        assertThat(progress.failed).isEqualTo(1)
        assertThat(progress.workerState).isEqualTo("RUNNING")
        assertThat(progress.currentItem).isEqualTo("item-6")
    }
}

private class FakeBatchQueueRepository(
    private val nextOrderIndex: Int = 0,
    private val recoverable: List<QueueEntrySnapshot> = emptyList(),
) : BatchQueueRepository {
    val createdBatches = mutableListOf<Triple<String, SourceType, Long>>()
    val insertedEntries = mutableListOf<QueueEntryInput>()
    val queueStats = MutableStateFlow(QueueStats(0, 0, 0, 0, 0, 0))

    override suspend fun createBatch(name: String, sourceType: SourceType, createdAt: Long): String {
        createdBatches += Triple(name, sourceType, createdAt)
        return "batch-1"
    }

    override suspend fun insertQueueEntries(entries: List<QueueEntryInput>, now: Long) {
        insertedEntries += entries
    }

    override suspend fun getNextOrderIndex(batchId: String): Int = nextOrderIndex

    override suspend fun getEntriesByStatuses(batchId: String, statuses: Set<QueueStatus>): List<QueueEntrySnapshot> = recoverable

    override suspend fun updateEntryStatus(entryId: String, status: QueueStatus, attempts: Int, lastError: String?, updatedAt: Long) = Unit

    override fun observeQueueStats(batchId: String): Flow<QueueStats> = queueStats
}

private class FakeBatchWorkScheduler : BatchWorkScheduler {
    val enqueued = mutableListOf<String>()
    val resumed = mutableListOf<String>()
    val workState = MutableStateFlow(BatchWorkState("ENQUEUED", 0, 0, 0, null))

    override suspend fun enqueueBatch(batchId: String) {
        enqueued += batchId
    }

    override suspend fun resumeBatch(batchId: String) {
        resumed += batchId
    }

    override fun observeBatchWork(batchId: String): Flow<BatchWorkState> = workState
}

class EnqueueBatchStagingTest {
    private val stager = br.com.pokescan.inventory.domain.inventory.photos.ImportedPhotoStager { batchId, uris ->
        uris.map { if (it.endsWith("falha")) it else "file:///scans/$batchId/${it.substringAfterLast('/')}" }
    }

    @Test
    fun `galeria entra na fila com a copia duravel e mantem a original se a copia falhar`() = runTest {
        val repo = FakeBatchQueueRepository()
        val useCase = EnqueueBatchUseCase(repo, FakeBatchWorkScheduler(), ClockProvider { 1L }, stager)

        useCase.execute("Galeria", SourceType.GALLERY, listOf("content://media/picker/1", "content://media/picker/falha"))

        assertThat(repo.insertedEntries.map { it.uri })
            .containsExactly("file:///scans/batch-1/1", "content://media/picker/falha").inOrder()
    }

    @Test
    fun `pasta e camera nao passam pela copia`() = runTest {
        val repo = FakeBatchQueueRepository()
        val useCase = EnqueueBatchUseCase(repo, FakeBatchWorkScheduler(), ClockProvider { 1L }, stager)

        useCase.execute("Pasta", SourceType.FOLDER, listOf("content://tree/a"))

        assertThat(repo.insertedEntries.map { it.uri }).containsExactly("content://tree/a")
    }
}
