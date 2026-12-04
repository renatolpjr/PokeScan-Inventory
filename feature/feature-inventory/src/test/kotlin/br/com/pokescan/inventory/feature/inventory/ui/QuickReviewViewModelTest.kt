package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.ConfirmItemWithCandidateUseCase
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ListReviewCandidatesUseCase
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObservePendingReviewItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickReviewViewModelTest {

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
    fun `deve confirmar candidato e avancar progresso`() = runTest {
        val repo = FakeInventoryRepository()
        val item = fakeItem("i1")
        repo.itemsFlow.value = listOf(item)
        repo.candidatesByItem[item.id] = listOf(
            ReviewCandidateOption(
                tcgdexId = "xy1-2",
                nome = "Ivysaur",
                numero = "2/146",
                colecao = "XY",
                raridade = "Comum",
                imagemUrl = null,
            ),
        )

        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
        )

        dispatcher.scheduler.advanceUntilIdle()
        val candidato = vm.uiState.value.candidatos.first()
        vm.confirmarCandidato(candidato)

        dispatcher.scheduler.advanceUntilIdle()

        assertThat(vm.uiState.value.confirmados).isEqualTo(1)
        assertThat(vm.uiState.value.finalizado).isTrue()
        assertThat(repo.updatedItems.last().tcgdexId).isEqualTo("xy1-2")
    }

    @Test
    fun `deve contabilizar pendente ao rejeitar e editar manualmente`() = runTest {
        val repo = FakeInventoryRepository()
        val item = fakeItem("i1")
        repo.itemsFlow.value = listOf(item)

        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
        )

        dispatcher.scheduler.advanceUntilIdle()
        vm.rejeitarTodosEEditarManual()
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(vm.uiState.value.pulados).isEqualTo(1)
        assertThat(vm.uiState.value.finalizado).isTrue()
    }

    @Test
    fun `confirmar o primeiro item mostra o segundo sem pular nenhum`() = runTest {
        val repo = FakeInventoryRepository()
        val itens = listOf(fakeItem("i1"), fakeItem("i2"), fakeItem("i3"))
        repo.itemsFlow.value = itens
        itens.forEach { item ->
            repo.candidatesByItem[item.id] = listOf(
                ReviewCandidateOption("xy1-${item.id}", "Carta ${item.id}", "1", "XY", null, null),
            )
        }

        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.itemAtual?.id).isEqualTo("i1")

        vm.confirmarCandidato(vm.uiState.value.candidatos.first())
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(vm.uiState.value.itemAtual?.id).isEqualTo("i2")
        assertThat(vm.uiState.value.indiceAtual).isEqualTo(1)
        assertThat(vm.uiState.value.total).isEqualTo(3)
    }

    @Test
    fun `lixeira apaga a carta atual e mostra a proxima`() = runTest {
        val repo = FakeInventoryRepository()
        repo.itemsFlow.value = listOf(fakeItem("i1"), fakeItem("i2"))

        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.itemAtual?.id).isEqualTo("i1")

        vm.excluirAtual()
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.deletedIds).containsExactly("i1")
        assertThat(vm.uiState.value.itemAtual?.id).isEqualTo("i2")
        assertThat(vm.uiState.value.excluidos).isEqualTo(1)
        assertThat(vm.uiState.value.fila.map { it.id }).containsExactly("i2")
    }

    private class FakeInventoryRepository : InventoryRepository {
        val itemsFlow = MutableStateFlow<List<ScannedCardItem>>(emptyList())
        val candidatesByItem = mutableMapOf<String, List<ReviewCandidateOption>>()
        val updatedItems = mutableListOf<ScannedCardItem>()

        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String = item.id
        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = MutableStateFlow(
            listOf(
                InventoryBatch(
                    id = "b1",
                    name = "Lote",
                    status = BatchStatus.OPEN,
                    sourceType = SourceType.CAMERA,
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
        )

        override fun observeAllItems(): Flow<List<ScannedCardItem>> = itemsFlow
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> =
            itemsFlow.map { list ->
                list.filter { it.reviewStatus == ReviewStatus.NEEDS_REVIEW || it.reviewStatus == ReviewStatus.UNIDENTIFIED }
            }
        override suspend fun getItemById(itemId: String): ScannedCardItem? = itemsFlow.value.firstOrNull { it.id == itemId }
        override suspend fun updateItem(item: ScannedCardItem) {
            updatedItems += item
            itemsFlow.value = itemsFlow.value.map { if (it.id == item.id) item else it }
        }

        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) = Unit
        val deletedIds = mutableListOf<String>()
        override suspend fun deleteItem(itemId: String) {
            deletedIds += itemId
            itemsFlow.value = itemsFlow.value.filterNot { it.id == itemId }
        }
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> = itemsFlow.value
        override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> =
            candidatesByItem[itemId].orEmpty()
    }

    private fun fakeItem(id: String): ScannedCardItem =
        ScannedCardItem(
            id = id,
            batchId = "b1",
            tcgdexId = "xy1-1",
            sku = "XY1-1-PT-NM-NORMAL",
            name = "Bulbasaur",
            cardVersion = CardVersion.NORMAL,
            condition = Condition.NM,
            stock = 1,
            confidenceScore = 55,
            reviewStatus = ReviewStatus.NEEDS_REVIEW,
            createdAt = 1,
            updatedAt = 1,
        )
}
