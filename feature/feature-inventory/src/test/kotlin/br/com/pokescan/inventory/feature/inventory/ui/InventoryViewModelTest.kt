package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryBatchesUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `deve refletir estado vazio`() = runTest {
        val repo = FakeInventoryRepository()
        val vm = InventoryViewModel(
            observeInventoryBatchesUseCase = ObserveInventoryBatchesUseCase(repo),
            observeInventoryItemsUseCase = ObserveInventoryItemsUseCase(repo),
        )

        dispatcher.scheduler.advanceUntilIdle()
        val state = vm.uiState.value

        assertThat(state.carregando).isFalse()
        assertThat(state.secoes).isEmpty()
        assertThat(state.totalCartas).isEqualTo(0)
    }

    @Test
    fun `deve carregar itens agrupados e contagem pendente`() = runTest {
        val repo = FakeInventoryRepository()
        repo.batchesFlow.value = listOf(
            InventoryBatch(
                id = "b1",
                name = "Lote teste",
                status = BatchStatus.OPEN,
                sourceType = SourceType.CAMERA,
                totalItems = 2,
                reviewedItems = 0,
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        repo.itemsFlow.value = listOf(
            fakeItem(id = "i1", batchId = "b1", stock = 2, reviewStatus = ReviewStatus.NEEDS_REVIEW),
            fakeItem(id = "i2", batchId = "b1", stock = 1, reviewStatus = ReviewStatus.CONFIRMED),
        )

        val vm = InventoryViewModel(
            observeInventoryBatchesUseCase = ObserveInventoryBatchesUseCase(repo),
            observeInventoryItemsUseCase = ObserveInventoryItemsUseCase(repo),
        )

        dispatcher.scheduler.advanceUntilIdle()
        val state = vm.uiState.value

        assertThat(state.secoes).hasSize(1)
        assertThat(state.totalCartas).isEqualTo(3)
        assertThat(state.totalPendentesRevisao).isEqualTo(1)
    }

    private class FakeInventoryRepository : InventoryRepository {
        val batchesFlow = MutableStateFlow<List<InventoryBatch>>(emptyList())
        val itemsFlow = MutableStateFlow<List<ScannedCardItem>>(emptyList())

        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String = item.id
        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = batchesFlow
        override fun observeAllItems(): Flow<List<ScannedCardItem>> = itemsFlow
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> = itemsFlow
        override suspend fun getItemById(itemId: String): ScannedCardItem? = itemsFlow.value.firstOrNull { it.id == itemId }
        override suspend fun updateItem(item: ScannedCardItem) = Unit
        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) = Unit
        override suspend fun deleteItem(itemId: String) = Unit
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> = itemsFlow.value
        override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> = emptyList()
    }

    private fun fakeItem(
        id: String,
        batchId: String,
        stock: Int,
        reviewStatus: ReviewStatus,
    ): ScannedCardItem {
        return ScannedCardItem(
            id = id,
            batchId = batchId,
            tcgdexId = "xy1-1",
            sku = "XY1-1-PT-NM-NORMAL",
            name = "Bulbasaur",
            stock = stock,
            cardVersion = CardVersion.NORMAL,
            condition = Condition.NM,
            confidenceScore = 80,
            reviewStatus = reviewStatus,
            createdAt = 1,
            updatedAt = 1,
        )
    }
}
