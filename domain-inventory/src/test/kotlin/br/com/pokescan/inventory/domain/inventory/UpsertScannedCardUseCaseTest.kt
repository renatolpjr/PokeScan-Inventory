package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class UpsertScannedCardUseCaseTest {
    @Test
    fun `deduplica por batch e sku somando stock`() = runTest {
        val repo = FakeInventoryRepository()
        val useCase = UpsertScannedCardUseCase(repo)

        useCase.execute(sample("1", "b1", "SV01-001", 1))
        useCase.execute(sample("2", "b1", "SV01-001", 3))
        useCase.execute(sample("3", "b2", "SV01-001", 2))

        assertThat(repo.batchSkuStock["b1|SV01-001"]).isEqualTo(4)
        assertThat(repo.batchSkuStock["b2|SV01-001"]).isEqualTo(2)
    }

    private fun sample(id: String, batchId: String, sku: String, stock: Int) = ScannedCardItem(
        id = id,
        batchId = batchId,
        tcgdexId = "sv01-001",
        sku = sku,
        name = "Bulbasaur",
        condition = Condition.NM,
        cardVersion = CardVersion.NORMAL,
        reviewStatus = ReviewStatus.NEEDS_REVIEW,
        stock = stock,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private class FakeInventoryRepository : InventoryRepository {
        val batchSkuStock = mutableMapOf<String, Int>()
        private val batches = MutableStateFlow(
            listOf(
                InventoryBatch(
                    id = "b1",
                    name = "Lote 1",
                    status = BatchStatus.OPEN,
                    sourceType = SourceType.CAMERA,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            ),
        )

        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String {
            val key = "${item.batchId}|${item.sku}"
            batchSkuStock[key] = (batchSkuStock[key] ?: 0) + item.stock
            return item.id
        }

        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = batches
        override fun observeAllItems(): Flow<List<ScannedCardItem>> = MutableStateFlow(emptyList())
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> = MutableStateFlow(emptyList())
        override suspend fun getItemById(itemId: String): ScannedCardItem? = null
        override suspend fun updateItem(item: ScannedCardItem) = Unit
        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) = Unit
        override suspend fun deleteItem(itemId: String) = Unit
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> = emptyList()
        override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> = emptyList()
    }
}
