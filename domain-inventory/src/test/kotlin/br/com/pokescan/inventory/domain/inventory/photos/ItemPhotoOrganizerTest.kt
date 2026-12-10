package br.com.pokescan.inventory.domain.inventory.photos

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.ConfirmItemWithCandidateUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class ItemPhotoOrganizerTest {

    private val repo = FakeRepository()
    private val store = FakeStore()
    private val logger = RecordingLogger()
    private var enabled = true
    private val organizer = DefaultItemPhotoOrganizer(
        repo,
        store,
        object : PhotoOrganizationPreference {
            override suspend fun isEnabled() = enabled
        },
        logger,
    )

    @Test
    fun `carta aprovada vai para a pasta do lote com o SKU e a URI nova fica no item`() = runTest {
        repo.put(item("1", sku = "SV01-001-PT-NRM-NM", photo = "file:///scans/b1/8f1c.jpg"))

        organizer.organizeItem("1")

        assertThat(store.placements.single())
            .isEqualTo(PhotoPlacement("file:///scans/b1/8f1c.jpg", "Lote câmera-b1", "SV01-001-PT-NRM-NM"))
        assertThat(repo.items.getValue("1").localPhotoUri).isEqualTo("content://media/Lote câmera-b1/SV01-001-PT-NRM-NM")
    }

    @Test
    fun `cartas em revisao ou nao identificadas ficam onde estao`() = runTest {
        repo.put(item("1", status = ReviewStatus.NEEDS_REVIEW))
        repo.put(item("2", status = ReviewStatus.UNIDENTIFIED, tcgdexId = "UNIDENTIFIED"))
        repo.put(item("3", photo = null))

        listOf("1", "2", "3").forEach { organizer.organizeItem(it) }

        assertThat(store.placements).isEmpty()
    }

    @Test
    fun `opcao desligada em Ajustes nao mexe nas fotos`() = runTest {
        enabled = false
        repo.put(item("1"))

        organizer.organizeItem("1")
        assertThat(organizer.organizeAll()).isEqualTo(0)

        assertThat(store.placements).isEmpty()
    }

    @Test
    fun `foto somada a outro item com o mesmo SKU vai para a pasta sem mudar nenhum item`() = runTest {
        val existente = item("1", photo = "content://media/1")
        repo.put(existente)
        val nova = item("2", photo = "file:///scans/b1/nova.jpg")

        organizer.organizeAfterSave(nova, remainingId = "1")

        assertThat(store.placements.single().sourceUri).isEqualTo("file:///scans/b1/nova.jpg")
        assertThat(repo.items.getValue("1").localPhotoUri).isEqualTo("content://media/1")
        assertThat(repo.photoUpdates).isEmpty()
    }

    @Test
    fun `falha ao mover nao lanca e vai para os registros`() = runTest {
        repo.put(item("1"))
        store.failWith = IOException("sem espaço")

        organizer.organizeItem("1")

        assertThat(repo.items.getValue("1").localPhotoUri).isEqualTo("file:///scans/b1/foto1.jpg")
        assertThat(logger.levels).containsExactly(LogLevel.AVISO)
    }

    @Test
    fun `store sem sucesso mantem a foto antiga e registra aviso`() = runTest {
        repo.put(item("1"))
        store.returnNull = true

        organizer.organizeItem("1")

        assertThat(repo.photoUpdates).isEmpty()
        assertThat(logger.titles).containsExactly("Foto não organizada")
    }

    @Test
    fun `organizar tudo conta so as fotos que mudaram`() = runTest {
        repo.put(item("1"))
        repo.put(item("2", status = ReviewStatus.CONFIRMED))
        repo.put(item("3", status = ReviewStatus.NEEDS_REVIEW))

        assertThat(organizer.organizeAll()).isEqualTo(2)
        // Segunda vez: já estão no lugar (a store devolve a mesma URI).
        assertThat(organizer.organizeAll()).isEqualTo(0)
    }

    @Test
    fun `organizar tudo apaga as copias que nenhum item referencia`() = runTest {
        repo.put(item("1", photo = "content://media/ficou"))

        organizer.organizeAll()

        assertThat(store.referencedSeen).containsExactly("content://media/ficou")
    }

    @Test
    fun `organizar tudo usa o item atual e nao o retrato antigo`() = runTest {
        repo.put(item("1", photo = "file:///scans/b1/foto1.jpg"))
        repo.afterSecondSnapshot = {
            // Outra organização termina entre a listagem e o processamento do item.
            repo.items["1"] = repo.items.getValue("1").copy(localPhotoUri = "content://media/ja-organizada")
        }

        organizer.organizeAll()

        assertThat(store.placements.single().sourceUri).isEqualTo("content://media/ja-organizada")
    }

    @Test
    fun `confirmar a carta na revisao organiza a foto com o SKU definitivo`() = runTest {
        repo.put(item("1", sku = "SV01-001-P1234ABCD-PT-NRM-NM", status = ReviewStatus.NEEDS_REVIEW))
        val confirm = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 5L }, photoOrganizer = organizer)

        confirm.execute(
            repo.items.getValue("1"),
            ReviewCandidateOption("sv01-002", "Pikachu", "002/198", "Escarlate e Violeta", null, null),
        )

        assertThat(store.placements.single().baseName).isEqualTo("SV01-002-PT-NRM-NM")
    }

    @Test
    fun `trocar a condicao renomeia a foto pelo novo SKU`() = runTest {
        repo.put(item("1", sku = "SV01-001-PT-NRM-NM"))
        val update = UpdateInventoryItemUseCase(repo, ClockProvider { 5L }, photoOrganizer = organizer)

        update.execute(repo.items.getValue("1").copy(condition = Condition.EX))

        assertThat(store.placements.single().baseName).isEqualTo("SV01-001-PT-NRM-EX")
    }

    @Test
    fun `marcar como revisada organiza a foto`() = runTest {
        repo.put(item("1", status = ReviewStatus.NEEDS_REVIEW))
        MarkItemReviewedUseCase(repo, ClockProvider { 5L }, photoOrganizer = organizer).execute("1")

        assertThat(store.placements).hasSize(1)
    }

    private fun item(
        id: String,
        sku: String = "SV01-001-PT-NRM-NM",
        status: ReviewStatus = ReviewStatus.AUTO_APPROVED,
        tcgdexId: String = "sv01-001",
        photo: String? = "file:///scans/b1/foto$id.jpg",
    ) = ScannedCardItem(
        id = id, batchId = "b1", tcgdexId = tcgdexId, sku = sku, name = "Sprigatito",
        localPhotoUri = photo, reviewStatus = status, createdAt = 1L, updatedAt = 1L,
    )

    private class FakeStore : BatchPhotoStore {
        val placements = mutableListOf<PhotoPlacement>()
        var failWith: Exception? = null
        var returnNull = false
        val referencedSeen = mutableSetOf<String>()

        override suspend fun deleteUnreferenced(referencedUris: Set<String>): Int {
            referencedSeen += referencedUris
            return 0
        }

        override suspend fun place(placement: PhotoPlacement): String? {
            failWith?.let { throw it }
            placements += placement
            if (returnNull) return null
            return if (placement.sourceUri.startsWith("content://media/")) {
                placement.sourceUri
            } else {
                "content://media/${placement.folderName}/${placement.baseName}"
            }
        }
    }

    private class RecordingLogger : AppLogger {
        val levels = mutableListOf<LogLevel>()
        val titles = mutableListOf<String>()
        override suspend fun log(level: LogLevel, type: LogType, title: String, message: String, detail: String?, tcgdexId: String?) {
            levels += level
            titles += title
        }
    }

    private class FakeRepository : InventoryRepository {
        val items = linkedMapOf<String, ScannedCardItem>()
        val photoUpdates = mutableListOf<Pair<String, String>>()

        fun put(item: ScannedCardItem) {
            items[item.id] = item
        }

        override suspend fun batchName(batchId: String) = "Lote câmera-$batchId"
        override suspend fun updateItemPhoto(itemId: String, photoUri: String) {
            photoUpdates += itemId to photoUri
            items[itemId] = items.getValue(itemId).copy(localPhotoUri = photoUri)
        }
        override suspend fun getItemById(itemId: String) = items[itemId]
        override suspend fun updateItem(item: ScannedCardItem) = put(item)
        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) {
            items[itemId] = items.getValue(itemId).copy(reviewStatus = ReviewStatus.CONFIRMED)
        }
        var afterSecondSnapshot: (() -> Unit)? = null
        private var snapshotCalls = 0
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> {
            val list = items.values.toList()
            if (++snapshotCalls == 2) afterSecondSnapshot?.invoke()
            return list
        }

        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem) = item.id
        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = flowOf(emptyList())
        override fun observeAllItems(): Flow<List<ScannedCardItem>> = flowOf(items.values.toList())
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> = flowOf(emptyList())
        override suspend fun deleteItem(itemId: String) {
            items.remove(itemId)
        }
        override suspend fun listReviewCandidates(itemId: String, language: String) = emptyList<ReviewCandidateOption>()
    }
}
