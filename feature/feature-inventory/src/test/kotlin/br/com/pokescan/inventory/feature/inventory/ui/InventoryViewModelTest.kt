package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.domain.inventory.InventoryBulkActionsUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.PhotoRequeuer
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
            bulkActions = InventoryBulkActionsUseCase(repo, ClockProvider { 0L }, requeuer),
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
            bulkActions = InventoryBulkActionsUseCase(repo, ClockProvider { 0L }, requeuer),
        )

        dispatcher.scheduler.advanceUntilIdle()
        val state = vm.uiState.value

        assertThat(state.secoes).hasSize(1)
        assertThat(state.totalCartas).isEqualTo(3)
        assertThat(state.totalPendentesRevisao).isEqualTo(1)
    }

    private val requeued = mutableListOf<Pair<String, List<String>>>()
    private val requeuer = PhotoRequeuer { batchId, uris -> requeued += batchId to uris }

    private fun vmWith(vararg items: ScannedCardItem): Pair<FakeInventoryRepository, InventoryViewModel> {
        val repo = FakeInventoryRepository()
        repo.itemsFlow.value = items.toList()
        val vm = InventoryViewModel(
            observeInventoryBatchesUseCase = ObserveInventoryBatchesUseCase(repo),
            observeInventoryItemsUseCase = ObserveInventoryItemsUseCase(repo),
            bulkActions = InventoryBulkActionsUseCase(repo, ClockProvider { 0L }, requeuer),
        )
        return repo to vm
    }

    @Test
    fun `abas separam prontas, revisar e nao identificadas`() = runTest {
        val (_, vm) = vmWith(
            fakeItem("a", "b1", 1, ReviewStatus.AUTO_APPROVED),
            fakeItem("c", "b1", 1, ReviewStatus.CONFIRMED),
            fakeItem("r", "b1", 1, ReviewStatus.NEEDS_REVIEW),
            fakeItem("u", "b1", 1, ReviewStatus.UNIDENTIFIED),
        )
        dispatcher.scheduler.advanceUntilIdle()

        val counts = vm.uiState.value.contagemPorAba
        assertThat(counts[InventoryTab.PRONTAS]).isEqualTo(2)
        assertThat(counts[InventoryTab.REVISAR]).isEqualTo(1)
        assertThat(counts[InventoryTab.NAO_IDENTIFICADAS]).isEqualTo(1)
        assertThat(counts[InventoryTab.TODAS]).isEqualTo(4)
        // Abre em "Todas".
        assertThat(vm.uiState.value.filtros.tab).isEqualTo(InventoryTab.TODAS)
        assertThat(vm.uiState.value.idsVisiveis).containsExactly("a", "c", "r", "u")

        vm.selecionarAba(InventoryTab.PRONTAS)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.idsVisiveis).containsExactly("a", "c")

        vm.selecionarAba(InventoryTab.NAO_IDENTIFICADAS)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.idsVisiveis).containsExactly("u")
    }

    @Test
    fun `selo Revisar so aparece nas cartas da aba Revisar`() = runTest {
        // Como no S24: aprovada automaticamente com 72% (limite padrão 60%) mostrava "Revisar"
        // estando em Prontas, e a aba Revisar ficava vazia.
        val (_, vm) = vmWith(
            fakeItem("auto72", "b1", 1, ReviewStatus.AUTO_APPROVED).copy(confidenceScore = 72),
            fakeItem("auto95", "b1", 1, ReviewStatus.AUTO_APPROVED).copy(confidenceScore = 95),
            fakeItem("conf", "b1", 1, ReviewStatus.CONFIRMED).copy(confidenceScore = 70),
            fakeItem("rev", "b1", 1, ReviewStatus.NEEDS_REVIEW).copy(confidenceScore = 90),
            fakeItem("unid", "b1", 1, ReviewStatus.UNIDENTIFIED).copy(confidenceScore = 10),
        )
        dispatcher.scheduler.advanceUntilIdle()

        val selos = vm.uiState.value.secoes.flatMap { it.itens }.associate { it.id to it.indicador }
        assertThat(selos).containsExactly(
            "auto72", IndicadorConfianca.MEDIA,
            "auto95", IndicadorConfianca.ALTA,
            "conf", IndicadorConfianca.REVISADA,
            "rev", IndicadorConfianca.REVISAR,
            "unid", IndicadorConfianca.BAIXA,
        )
        val comSeloRevisar = selos.filterValues { it == IndicadorConfianca.REVISAR }.keys
        assertThat(vm.uiState.value.contagemPorAba[InventoryTab.REVISAR]).isEqualTo(comSeloRevisar.size)

        vm.selecionarAba(InventoryTab.REVISAR)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.idsVisiveis).containsExactlyElementsIn(comSeloRevisar)
        // Aviso "pendentes de revisão" e fila da revisão rápida: a revisar + não identificadas.
        assertThat(vm.uiState.value.totalPendentesRevisao).isEqualTo(2)
    }

    @Test
    fun `reprocessar nao identificadas devolve as fotos a fila e remove os itens`() = runTest {
        val (repo, vm) = vmWith(
            fakeItem("u1", "b1", 1, ReviewStatus.UNIDENTIFIED),
            fakeItem("u2", "b1", 1, ReviewStatus.UNIDENTIFIED),
            fakeItem("ok", "b1", 1, ReviewStatus.CONFIRMED),
        )
        vm.selecionarAba(InventoryTab.NAO_IDENTIFICADAS)
        dispatcher.scheduler.advanceUntilIdle()

        vm.reprocessarTodasNaoIdentificadas()
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(requeued).hasSize(1)
        assertThat(requeued.single().second).containsExactly("file:///u1.jpg", "file:///u2.jpg")
        assertThat(repo.itemsFlow.value.map { it.id }).containsExactly("ok")
    }

    @Test
    fun `selecao em massa e busca por nome`() = runTest {
        val (repo, vm) = vmWith(
            fakeItem("p1", "b1", 1, ReviewStatus.CONFIRMED),
            fakeItem("p2", "b1", 1, ReviewStatus.CONFIRMED),
        )
        dispatcher.scheduler.advanceUntilIdle()

        vm.selecionarTodosVisiveis()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.selecionados).containsExactly("p1", "p2")

        vm.excluirSelecionados()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(repo.itemsFlow.value).isEmpty()
        assertThat(vm.uiState.value.selecionando).isFalse()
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
        override suspend fun deleteItem(itemId: String) {
            itemsFlow.value = itemsFlow.value.filterNot { it.id == itemId }
        }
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
            localPhotoUri = "file:///$id.jpg",
            createdAt = 1,
            updatedAt = 1,
        )
    }
}
