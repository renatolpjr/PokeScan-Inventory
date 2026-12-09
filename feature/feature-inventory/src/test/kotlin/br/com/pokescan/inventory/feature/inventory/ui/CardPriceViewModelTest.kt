package br.com.pokescan.inventory.feature.inventory.ui

import androidx.lifecycle.SavedStateHandle
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceStatus
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Preço/link do MYP no detalhe acompanham a carta corrigida, e não a de quando a tela abriu. */
@OptIn(ExperimentalCoroutinesApi::class)
class CardPriceViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val item = ScannedCardItem(
        id = "a", batchId = "b", tcgdexId = "pw-old", sku = "s", name = "Lechonk", cardNumber = "012/070",
        languageCode = "zh", confidenceScore = 60, reviewStatus = ReviewStatus.NEEDS_REVIEW, createdAt = 1, updatedAt = 1,
    )

    @Test
    fun `trocar a carta no detalhe mostra o link da carta nova e busca o preco dela`() = runTest(dispatcher) {
        val repo = FakeInventoryRepository(item)
        val prices = FakeMarketPrices()
        prices.saved["pw-old"] = price("pw-old", "https://mypcards.com/pokemon/produto/1/antigo")
        val vm = viewModel(repo, prices)
        backgroundScope.launch { vm.uiState.collect {} }
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.preco?.productUrl).endsWith("/antigo")
        assertThat(prices.corrections).isEmpty()

        // Salvar no detalhe com outra carta do catálogo.
        repo.items.value = listOf(item.copy(tcgdexId = "pw-new", cardNumber = "012/071"))
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(prices.corrections).containsExactly("pw-new")
        assertThat(vm.uiState.value.preco?.tcgdexId).isEqualTo("pw-new")
        assertThat(vm.uiState.value.preco?.productUrl).endsWith("/novo")
    }

    @Test
    fun `corrigir so a numeracao refaz o link da mesma carta`() = runTest(dispatcher) {
        val repo = FakeInventoryRepository(item)
        val prices = FakeMarketPrices()
        val vm = viewModel(repo, prices)
        backgroundScope.launch { vm.uiState.collect {} }
        dispatcher.scheduler.advanceUntilIdle()

        repo.items.value = listOf(item.copy(cardNumber = "012/071"))
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(prices.corrections).containsExactly("pw-old")

        // Mudança que não mexe na identificação (preço aplicado ao item) não refaz nada.
        repo.items.value = listOf(item.copy(cardNumber = "012/071", price = 10.0))
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(prices.corrections).containsExactly("pw-old")
    }

    private fun viewModel(repo: FakeInventoryRepository, prices: FakeMarketPrices) = CardPriceViewModel(
        observeInventoryItemsUseCase = ObserveInventoryItemsUseCase(repo),
        marketPriceRepository = prices,
        scheduler = object : PriceUpdateScheduler {
            override fun updateInventoryPrices(force: Boolean) = Unit
            override fun observeState(): Flow<PriceUpdateState> = flowOf(PriceUpdateState())
        },
        savedStateHandle = SavedStateHandle(mapOf("itemId" to "a")),
    )

    private fun price(id: String, url: String) = MarketPrice(
        tcgdexId = id, languageCode = "zh", status = MarketPriceStatus.FOUND,
        min = 1.0, avg = 2.0, max = 3.0, productUrl = url, fetchedAt = 1,
    )

    private inner class FakeMarketPrices : MarketPriceRepository {
        val saved = mutableMapOf<String, MarketPrice>()
        private val flow = MutableStateFlow<Map<String, MarketPrice>>(emptyMap())
        val corrections = mutableListOf<String>()

        override fun observePrices(): Flow<Map<String, MarketPrice>> = flow
        override fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPrice?> {
            flow.value = saved.toMap()
            return flow.map { it[tcgdexId] }
        }
        override suspend fun refresh(tcgdexId: String, languageCode: String): MarketPrice? = null
        override suspend fun refreshAfterCorrection(tcgdexId: String, languageCode: String): MarketPrice {
            corrections += tcgdexId
            val novo = price(tcgdexId, "https://mypcards.com/pokemon/produto/2/novo")
            saved[tcgdexId] = novo
            flow.value = saved.toMap()
            return novo
        }
    }

    private class FakeInventoryRepository(item: ScannedCardItem) : InventoryRepository {
        val items = MutableStateFlow(listOf(item))
        override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String = item.id
        override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) = Unit
        override fun observeBatches(): Flow<List<InventoryBatch>> = flowOf(emptyList())
        override fun observeAllItems(): Flow<List<ScannedCardItem>> = items
        override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> = items
        override suspend fun getItemById(itemId: String): ScannedCardItem? = items.value.firstOrNull { it.id == itemId }
        override suspend fun updateItem(item: ScannedCardItem) = Unit
        override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) = Unit
        override suspend fun deleteItem(itemId: String) = Unit
        override suspend fun listItemsSnapshot(): List<ScannedCardItem> = items.value
        override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> = emptyList()
    }
}
