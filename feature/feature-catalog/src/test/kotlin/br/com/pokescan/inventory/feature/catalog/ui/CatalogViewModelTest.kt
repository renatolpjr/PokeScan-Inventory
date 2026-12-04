package br.com.pokescan.inventory.feature.catalog.ui

import androidx.lifecycle.SavedStateHandle
import br.com.pokescan.inventory.domain.inventory.CatalogCardInfo
import br.com.pokescan.inventory.domain.inventory.CatalogRepository
import br.com.pokescan.inventory.domain.inventory.CatalogSetInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSource
import br.com.pokescan.inventory.domain.inventory.carddata.BackupStatus
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataBackupSettings
import br.com.pokescan.inventory.domain.inventory.CatalogSyncState
import br.com.pokescan.inventory.domain.inventory.CatalogSyncStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeCatalogRepository()
    private val backup = FakeBackupSettings()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `lista colecoes do idioma e totaliza cartas`() = runTest(dispatcher) {
        val vm = CatalogViewModel(repo, backup)
        val job = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.language).isEqualTo("pt")
        assertThat(state.sets.map { it.id }).containsExactly("sv01", "base1")
        assertThat(state.totalCards).isEqualTo(258)
        assertThat(state.syncedSets).isEqualTo(1)
        job.cancel()
    }

    @Test
    fun `busca ignora acentos e encontra pela sigla`() = runTest(dispatcher) {
        val vm = CatalogViewModel(repo, backup)
        val job = launch { vm.uiState.collect {} }

        vm.buscar("escarlate")
        advanceUntilIdle()
        assertThat(vm.uiState.value.sets.map { it.id }).containsExactly("sv01")

        vm.buscar("svi")
        advanceUntilIdle()
        assertThat(vm.uiState.value.sets.map { it.id }).containsExactly("sv01")
        job.cancel()
    }

    @Test
    fun `troca de idioma e sincronizacoes chamam o repositorio`() = runTest(dispatcher) {
        val vm = CatalogViewModel(repo, backup)
        val job = launch { vm.uiState.collect {} }

        vm.selecionarIdioma("en")
        advanceUntilIdle()
        assertThat(vm.uiState.value.sets).isEmpty()

        vm.sincronizarIdioma()
        vm.sincronizarColecao("sv02")
        vm.sincronizarTudo()
        vm.alternarSincronizacaoAutomatica(false)
        advanceUntilIdle()

        assertThat(repo.calls).containsExactly("lang:en", "set:en:sv02", "all", "auto:false").inOrder()
        assertThat(vm.uiState.value.autoSyncEnabled).isFalse()
        job.cancel()
    }

    @Test
    fun `tela da colecao indica sincronizacao em andamento dela`() = runTest(dispatcher) {
        repo.status.value = CatalogSyncStatus(state = CatalogSyncState.RUNNING, language = "pt", setId = "sv01")
        val vm = CatalogSetViewModel(repo, SavedStateHandle(mapOf("language" to "pt", "setId" to "sv01")))
        val job = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(vm.uiState.value.set?.name).isEqualTo("Escarlate e Violeta")
        assertThat(vm.uiState.value.cards).hasSize(1)
        assertThat(vm.uiState.value.syncingThisSet).isTrue()

        vm.sincronizar()
        assertThat(repo.calls).contains("set:pt:sv01")
        job.cancel()
    }

    @Test
    fun `fonte por idioma so aceita PokeWallet onde ela tem colecoes`() = runTest(dispatcher) {
        val vm = CatalogViewModel(repo, backup)
        val job = launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertThat(vm.uiState.value.pokeWalletAvailable).isFalse()

        // Português: a PokéWallet não tem coleções, a escolha é ignorada.
        vm.escolherFonte(CatalogSource.POKEWALLET)
        advanceUntilIdle()
        assertThat(repo.calls).isEmpty()

        vm.selecionarIdioma("zh-tw")
        vm.escolherFonte(CatalogSource.POKEWALLET)
        advanceUntilIdle()
        assertThat(repo.calls).containsExactly("source:zh-tw:POKEWALLET")
        assertThat(vm.uiState.value.source).isEqualTo(CatalogSource.POKEWALLET)
        assertThat(vm.uiState.value.pokeWalletAvailable).isTrue()
        assertThat(vm.uiState.value.pokeWallet?.configured).isTrue()
        job.cancel()
    }

    private class FakeBackupSettings : CardDataBackupSettings {
        override fun observeStatus(): Flow<BackupStatus> = MutableStateFlow(
            BackupStatus(true, "Ajustes", 3, 100, 10, 1000, null, null, null),
        )
        override suspend fun saveKey(key: String) = Unit
        override suspend fun clearKey() = Unit
    }

    private class FakeCatalogRepository : CatalogRepository {
        val calls = mutableListOf<String>()
        val status = MutableStateFlow(CatalogSyncStatus())
        private val autoSync = MutableStateFlow(true)
        private val sets = MutableStateFlow(
            listOf(
                set("sv01", "Escarlate e Violeta", code = "SVI", cards = 258, syncedAt = 1L),
                set("base1", "Conjunto Básico", code = null, cards = 0, syncedAt = null),
            ),
        )

        override fun observeSets(language: String): Flow<List<CatalogSetInfo>> =
            sets.map { all -> all.filter { it.language == language } }

        override fun observeSet(language: String, setId: String): Flow<CatalogSetInfo?> =
            sets.map { all -> all.firstOrNull { it.language == language && it.id == setId } }

        override fun observeCards(language: String, setId: String): Flow<List<CatalogCardInfo>> =
            MutableStateFlow(listOf(CatalogCardInfo("$setId-001", "001", "Pineco", null)))

        override fun observeSyncStatus(): Flow<CatalogSyncStatus> = status
        override fun observeAutoSyncEnabled(): Flow<Boolean> = autoSync

        override suspend fun setAutoSyncEnabled(enabled: Boolean) {
            calls += "auto:$enabled"
            autoSync.value = enabled
        }

        override fun syncAll() {
            calls += "all"
        }

        override fun syncLanguage(language: String) {
            calls += "lang:$language"
        }

        override fun syncSet(language: String, setId: String) {
            calls += "set:$language:$setId"
        }

        val sources = MutableStateFlow(mapOf<String, CatalogSource>())

        override fun observeSource(language: String): Flow<CatalogSource> =
            sources.map { it[language] ?: CatalogSource.TCGDEX }

        override suspend fun setSource(language: String, source: CatalogSource) {
            calls += "source:$language:${source.name}"
            sources.value = sources.value + (language to source)
        }

        private fun set(id: String, name: String, code: String?, cards: Int, syncedAt: Long?) = CatalogSetInfo(
            id = id,
            language = "pt",
            name = name,
            printedCode = code,
            printedTotal = 198,
            total = 258,
            syncedCards = cards,
            lastSyncedAt = syncedAt,
            releaseDate = null,
            logoUrl = null,
            symbolUrl = null,
        )
    }
}
