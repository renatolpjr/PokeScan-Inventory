package br.com.pokescan.inventory.feature.inventory.ui

import androidx.lifecycle.SavedStateHandle
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.GetCardIdentityUseCase
import br.com.pokescan.inventory.domain.inventory.GetInventoryItemByIdUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryBulkActionsUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ManualCardLookup
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.PhotoRequeuer
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.UpsertScannedCardUseCase
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.domain.inventory.photo.CardPhotoRotator
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import br.com.pokescan.inventory.domain.inventory.photo.RotateItemPhotoUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/** "Marcar revisado" no detalhe: salva o que estiver pendente, marca e volta para a tela anterior. */
@OptIn(ExperimentalCoroutinesApi::class)
class CardDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeRepository()
    private var resultado: List<CardMatch> = emptyList()
    private val buscados = mutableListOf<String>()
    private val lookup: ManualCardLookup =
        Proxy.newProxyInstance(ManualCardLookup::class.java.classLoader, arrayOf(ManualCardLookup::class.java)) { _, metodo, args ->
            if (metodo.name == "findCards") {
                buscados += args[1] as String
                resultado
            } else {
                emptyList<Any>()
            }
        } as ManualCardLookup

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        repo.itemsFlow.value = listOf(item())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `marcar revisado marca a carta e manda voltar para a tela anterior`() = runTest {
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.revisados).containsExactly("i1")
        assertThat(repo.atualizados).isEmpty() // nada pendente: não regrava o item
        assertThat(vm.uiState.value.reviewStatus).isEqualTo(ReviewStatus.CONFIRMED)
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.CartaRevisada(MENSAGEM_REVISADA))
    }

    @Test
    fun `marcar revisado troca o SKU provisorio pelo da carta e mostra o novo`() = runTest {
        repo.itemsFlow.value = listOf(item().copy(sku = "XY1-1-PEA240297-PT-NRM-NM"))
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.atualizados.last().sku).isEqualTo("XY1-1-PT-NRM-NM")
        assertThat(repo.atualizados.last().reviewStatus).isEqualTo(ReviewStatus.CONFIRMED)
        assertThat(vm.uiState.value.sku).isEqualTo("XY1-1-PT-NRM-NM")
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.CartaRevisada(MENSAGEM_REVISADA))
    }

    @Test
    fun `marcar revisado com copia igual no lote soma e avisa`() = runTest {
        repo.itemsFlow.value = listOf(item().copy(sku = "XY1-1-PEA240297-PT-NRM-NM"))
        repo.mesclarEm = "outro"
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.CartaRevisada(MENSAGEM_REVISADA_SOMADA))
    }

    @Test
    fun `com alteracoes nao salvas salva antes de marcar e voltar`() = runTest {
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        vm.onAction(CardDetailAction.AtualizarQuantidade("3"))
        assertThat(vm.uiState.value.podeSalvar).isTrue()

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.atualizados.single().stock).isEqualTo(3)
        assertThat(repo.revisados).containsExactly("i1")
        assertThat(vm.uiState.value.podeSalvar).isFalse()
        // Só o evento de voltar: o "Alterações salvas" do botão Salvar não aparece aqui.
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.CartaRevisada(MENSAGEM_REVISADA))
    }

    @Test
    fun `alteracao que soma com outro item do mesmo SKU marca o item que ficou`() = runTest {
        repo.mesclarEm = "i2"
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        vm.onAction(CardDetailAction.AtualizarQuantidade("2"))

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.revisados).containsExactly("i2")
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.CartaRemovida(MENSAGEM_MESCLADA))
    }

    @Test
    fun `selo da lista mostra Revisada para carta confirmada mesmo com confianca baixa`() {
        val revisada = item().copy(reviewStatus = ReviewStatus.CONFIRMED, confidenceScore = 54).toListItem()
        assertThat(revisada.indicador).isEqualTo(IndicadorConfianca.REVISADA)

        val pendente = item().copy(reviewStatus = ReviewStatus.NEEDS_REVIEW, confidenceScore = 70).toListItem()
        assertThat(pendente.indicador).isEqualTo(IndicadorConfianca.REVISAR)
    }

    @Test
    fun `se o salvamento falha fica na tela, avisa e nao marca`() = runTest {
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        vm.onAction(CardDetailAction.AtualizarPreco("abc"))

        vm.onAction(CardDetailAction.MarcarRevisado)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.revisados).isEmpty()
        val evento = vm.eventos.first()
        assertThat(evento).isInstanceOf(InventoryEvent.Mensagem::class.java)
        assertThat(evento.mensagem).startsWith("Preço inválido")
    }

    @Test
    fun `botao salvar continua avisando e sem voltar`() = runTest {
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        vm.onAction(CardDetailAction.AtualizarQuantidade("2"))

        vm.onAction(CardDetailAction.Salvar)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.revisados).isEmpty()
        assertThat(vm.eventos.first()).isEqualTo(InventoryEvent.Mensagem("Alterações salvas com sucesso"))
    }

    @Test
    fun `total pela metade nao busca nem troca o que esta sendo digitado`() = runTest {
        resultado = listOf(carta("SV2P-079", "079/071"))
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.AtualizarNumero("079/07"))
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(buscados).isEmpty()
        assertThat(vm.uiState.value.numero).isEqualTo("079/07")
        assertThat(vm.uiState.value.opcoesCarta).isEmpty()
    }

    @Test
    fun `numero sem total mostra as opcoes e nao preenche sozinho`() = runTest {
        resultado = listOf(carta("SV2P-079", "079/071"))
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.AtualizarNumero("79"))
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(buscados).containsExactly("79")
        assertThat(vm.uiState.value.numero).isEqualTo("79")
        assertThat(vm.uiState.value.opcoesCarta.map { it.tcgdexId }).containsExactly("SV2P-079")
    }

    @Test
    fun `numero completo com varias cartas abre as opcoes e com uma so preenche`() = runTest {
        resultado = listOf(carta("SV2P-079", "079/071"), carta("SV5M-079", "079/071"))
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.AtualizarNumero("079/071"))
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.opcoesCarta.map { it.tcgdexId }).containsExactly("SV2P-079", "SV5M-079")

        vm.onAction(CardDetailAction.EscolherCarta(resultado[1]))
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.colecaoId).isEqualTo("SV5M")
        assertThat(vm.uiState.value.opcoesCarta).isEmpty()

        resultado = listOf(carta("SV5M-079", "079/071"))
        vm.onAction(CardDetailAction.AtualizarNumero("79/71"))
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.numero).isEqualTo("079/071")
    }

    @Test
    fun `preenchimento pelo numero mostra nome mais numeracao e grava so o nome`() = runTest {
        resultado = listOf(carta("SV5M-079", "079/071"))
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.AtualizarNumero("079/071"))
        dispatcher.scheduler.advanceUntilIdle()
        val estado = vm.uiState.value
        assertThat(estado.nome).isEqualTo("Excadrill")
        // O campo Nome mostra a numeração no fim (fora do texto editável) e o título também.
        assertThat(sufixoNumeracao(estado.nome, estado.numero)).isEqualTo("(079/071)")
        assertThat(ItemNames.displayName(estado.nome, estado.numero)).isEqualTo("Excadrill (079/071)")

        vm.onAction(CardDetailAction.Salvar)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(repo.atualizados.last().name).isEqualTo("Excadrill")
        assertThat(repo.atualizados.last().cardNumber).isEqualTo("079/071")
    }

    @Test
    fun `numeracao digitada no nome nao se repete ao salvar`() = runTest {
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()
        vm.onAction(CardDetailAction.AtualizarNome("Bulbasaur (001/146)"))
        assertThat(sufixoNumeracao("Bulbasaur (001/146)", "001/146")).isNull()

        vm.onAction(CardDetailAction.Salvar)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(repo.atualizados.last().name).isEqualTo("Bulbasaur")
    }

    @Test
    fun `reprocessar fica no detalhe e abre o item novo da mesma foto`() = runTest {
        repo.itemsFlow.value = listOf(item().copy(localPhotoUri = "file:///fotos/a.jpg"))
        requeuer = PhotoRequeuer { _, uris ->
            // O worker reconhece de novo: cria um item novo com a mesma foto.
            repo.itemsFlow.value = repo.itemsFlow.value + item().copy(
                id = "i2",
                name = "Excadrill",
                cardNumber = "079/071",
                localPhotoUri = uris.single(),
                createdAt = System.currentTimeMillis(),
            )
        }
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onAction(CardDetailAction.Reprocessar)
        dispatcher.scheduler.advanceUntilIdle()

        val evento = vm.eventos.first()
        assertThat(evento).isInstanceOf(InventoryEvent.CartaReprocessada::class.java)
        assertThat((evento as InventoryEvent.CartaReprocessada).novoItemId).isEqualTo("i2")
        assertThat(evento.mensagem).contains("Excadrill 079/071")
    }

    @Test
    fun `detalhe aberto pelo reprocessamento mostra o resultado uma vez`() = runTest {
        val vm = viewModel(aviso = "Reprocessada: Excadrill 079/071 (90%), aprovada.")
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(vm.eventos.first())
            .isEqualTo(InventoryEvent.Mensagem("Reprocessada: Excadrill 079/071 (90%), aprovada."))
    }

    @Test
    fun `situacao do numero digitado`() {
        assertThat(numeroDigitado("079/071")).isEqualTo(NumeroDigitado.COMPLETO)
        assertThat(numeroDigitado("41/86")).isEqualTo(NumeroDigitado.COMPLETO)
        assertThat(numeroDigitado("TG05/TG30")).isEqualTo(NumeroDigitado.COMPLETO)
        assertThat(numeroDigitado("079/07")).isEqualTo(NumeroDigitado.TOTAL_INCOMPLETO)
        assertThat(numeroDigitado("079/")).isEqualTo(NumeroDigitado.TOTAL_INCOMPLETO)
        assertThat(numeroDigitado("79")).isEqualTo(NumeroDigitado.SEM_TOTAL)
        assertThat(numeroDigitado("")).isEqualTo(NumeroDigitado.INVALIDO)
    }

    private fun carta(id: String, numero: String) = CardMatch(
        tcgdexId = id,
        language = "ja",
        name = if (id.startsWith("SV2P")) "Rabsca" else "Excadrill",
        setId = id.substringBefore('-'),
        setName = null,
        setCode = null,
        fullNumber = numero,
        rarity = "AR",
        imageUrl = "https://assets.tcgdex.net/ja/$id",
    )

    private var requeuer = PhotoRequeuer { _, _ -> }

    private fun viewModel(aviso: String? = null): CardDetailViewModel {
        val clock = ClockProvider { 10L }
        val rotator = object : CardPhotoRotator {
            override suspend fun rotate(uri: String, degrees: Int) = PhotoRotationResult.Saved(uri)
        }
        return CardDetailViewModel(
            getInventoryItemByIdUseCase = GetInventoryItemByIdUseCase(repo),
            updateInventoryItemUseCase = UpdateInventoryItemUseCase(repo, clock),
            markItemReviewedUseCase = MarkItemReviewedUseCase(repo, clock),
            deleteInventoryItemUseCase = DeleteInventoryItemUseCase(repo),
            getCardIdentityUseCase = GetCardIdentityUseCase(repo),
            cardDataRepository = semUso(),
            manualCardLookup = lookup,
            bulkActions = InventoryBulkActionsUseCase(repo, clock, requeuer),
            observeInventoryItemsUseCase = ObserveInventoryItemsUseCase(repo),
            upsertScannedCardUseCase = UpsertScannedCardUseCase(repo),
            rotateItemPhotoUseCase = RotateItemPhotoUseCase(rotator, repo, clock),
            savedStateHandle = SavedStateHandle(mapOf("itemId" to "i1", "aviso" to aviso)),
        )
    }

    /** Dependência que estes testes não usam: qualquer chamada devolve null. */
    private inline fun <reified T> semUso(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    private fun item() = ScannedCardItem(
        id = "i1",
        batchId = "b1",
        tcgdexId = "xy1-1",
        sku = "XY1-1-PT-NRM-NM", // já é o SKU dos dados da carta
        name = "Bulbasaur",
        cardVersion = CardVersion.NORMAL,
        condition = Condition.NM,
        stock = 1,
        confidenceScore = 55,
        reviewStatus = ReviewStatus.NEEDS_REVIEW,
        createdAt = 1,
        updatedAt = 1,
    )

    private class FakeRepository : InventoryRepository {
        val itemsFlow = MutableStateFlow<List<ScannedCardItem>>(emptyList())
        val atualizados = mutableListOf<ScannedCardItem>()
        val revisados = mutableListOf<String>()

        /** Simula SKU igual a outro item: o estoque vai para [mesclarEm] e este item some. */
        var mesclarEm: String? = null

        override suspend fun updateItemMergingDuplicates(item: ScannedCardItem): String {
            val destino = mesclarEm ?: return super.updateItemMergingDuplicates(item)
            itemsFlow.value = itemsFlow.value.filterNot { it.id == item.id }
            return destino
        }

        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String = item.id
        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = MutableStateFlow(
            listOf(InventoryBatch(id = "b1", name = "Lote", status = BatchStatus.OPEN, sourceType = SourceType.CAMERA, createdAt = 1, updatedAt = 1)),
        )
        override fun observeAllItems(): Flow<List<ScannedCardItem>> = itemsFlow
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> = itemsFlow
        override suspend fun getItemById(itemId: String): ScannedCardItem? = itemsFlow.value.firstOrNull { it.id == itemId }
        override suspend fun updateItem(item: ScannedCardItem) {
            atualizados += item
            itemsFlow.value = itemsFlow.value.map { if (it.id == item.id) item else it }
        }
        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) {
            revisados += itemId
        }
        override suspend fun deleteItem(itemId: String) = Unit
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> = itemsFlow.value
        override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> = emptyList()
    }
}
