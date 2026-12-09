package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.ConfirmItemWithCandidateUseCase
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ListReviewCandidatesUseCase
import br.com.pokescan.inventory.domain.inventory.ManualCardLookup
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObservePendingReviewItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.photo.CardPhotoRotator
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import br.com.pokescan.inventory.domain.inventory.photo.RotateItemPhotoUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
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
import java.lang.reflect.Proxy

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
    fun `lote antigo com 3 candidatas ganha as cartas do catalogo com o mesmo numero`() = runTest {
        val repo = FakeInventoryRepository()
        val item = fakeItem("i1").copy(cardNumber = "079/071", languageCode = "ja")
        repo.itemsFlow.value = listOf(item)
        repo.candidatesByItem[item.id] = (1..3).map { n ->
            ReviewCandidateOption(tcgdexId = "SV2P-0$n", nome = "Rabsca $n", numero = "079/071", colecao = "SV2P", raridade = null, imagemUrl = null)
        }
        val buscados = mutableListOf<String>()
        val lookup = Proxy.newProxyInstance(ManualCardLookup::class.java.classLoader, arrayOf(ManualCardLookup::class.java)) { _, metodo, args ->
            if (metodo.name == "findCards") {
                buscados += args[1] as String
                // Uma repetida (já salva) e 12 novas: a lista para em MAX_CANDIDATAS.
                listOf(carta("SV2P-01", "Rabsca 1")) + (1..12).map { carta("SV5M-$it", "Excadrill $it") }
            } else {
                emptyList<Any>()
            }
        } as ManualCardLookup

        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
            manualCardLookup = lookup,
        )
        dispatcher.scheduler.advanceUntilIdle()

        val ids = vm.uiState.value.candidatos.map { it.tcgdexId }
        assertThat(buscados).containsExactly("079/071")
        assertThat(ids).hasSize(MAX_CANDIDATAS)
        assertThat(ids.take(4)).containsExactly("SV2P-01", "SV2P-02", "SV2P-03", "SV5M-1").inOrder()
        assertThat(ids).containsNoDuplicates()
    }

    private fun carta(id: String, nome: String) = CardMatch(
        tcgdexId = id,
        language = "ja",
        name = nome,
        setId = id.substringBefore('-'),
        setName = null,
        setCode = null,
        fullNumber = "079/071",
        rarity = null,
        imageUrl = null,
    )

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

    @Test
    fun `girar a foto sem permissao de escrita troca a foto do item pela copia e oferece reprocessar`() = runTest {
        val repo = FakeInventoryRepository()
        repo.itemsFlow.value = listOf(fakeItem("i1").copy(localPhotoUri = "content://pasta/carta.jpg"))
        val girados = mutableListOf<Pair<String, Int>>()
        val rotator = object : CardPhotoRotator {
            override suspend fun rotate(uri: String, degrees: Int): PhotoRotationResult {
                girados += uri to degrees
                return PhotoRotationResult.SavedCopy("file:///app/fotos/carta_1.jpg")
            }
        }
        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
            rotateItemPhotoUseCase = RotateItemPhotoUseCase(rotator, repo, ClockProvider { 20L }),
        )
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(QuickReviewAction.GirarFoto("i1", 90))
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(girados).containsExactly("content://pasta/carta.jpg" to 90)
        assertThat(repo.itemsFlow.value.single().localPhotoUri).isEqualTo("file:///app/fotos/carta_1.jpg")
        assertThat(vm.uiState.value.fila.single().imagemUri).isEqualTo("file:///app/fotos/carta_1.jpg")
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA_COPIA))
    }

    @Test
    fun `girar a foto no proprio arquivo nao mexe no item`() = runTest {
        val repo = FakeInventoryRepository()
        repo.itemsFlow.value = listOf(fakeItem("i1").copy(localPhotoUri = "content://pasta/carta.jpg"))
        val rotator = object : CardPhotoRotator {
            override suspend fun rotate(uri: String, degrees: Int) = PhotoRotationResult.Saved(uri)
        }
        val vm = QuickReviewViewModel(
            observePendingReviewItemsUseCase = ObservePendingReviewItemsUseCase(repo),
            listReviewCandidatesUseCase = ListReviewCandidatesUseCase(repo),
            confirmItemWithCandidateUseCase = ConfirmItemWithCandidateUseCase(repo, ClockProvider { 10L }),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, ClockProvider { 10L }),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, ClockProvider { 10L }),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
            rotateItemPhotoUseCase = RotateItemPhotoUseCase(rotator, repo, ClockProvider { 20L }),
        )
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(QuickReviewAction.GirarFoto("i1", 180))
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.updatedItems).isEmpty()
        assertThat(FotoRevisoes.revisao("content://pasta/carta.jpg")).isAtLeast(1)
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA))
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
