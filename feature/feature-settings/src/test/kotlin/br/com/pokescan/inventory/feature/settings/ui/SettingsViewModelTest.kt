package br.com.pokescan.inventory.feature.settings.ui

import br.com.pokescan.inventory.core.model.RecognitionSettings
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import br.com.pokescan.inventory.domain.inventory.ExportInventoryCsvUseCase
import br.com.pokescan.inventory.domain.inventory.FallbackApiKeyRepository
import br.com.pokescan.inventory.domain.inventory.ManageFallbackApiKeyUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveRecognitionSettingsUseCase
import br.com.pokescan.inventory.domain.inventory.UpdateRecognitionSettingsUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val keyRepo = FakeApiKeyRepository()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `deve bloquear consentimento sem fallback`() = runTest {
        val repo = FakeSettingsRepository()
        val vm = SettingsViewModel(
            observeRecognitionSettingsUseCase = ObserveRecognitionSettingsUseCase(repo),
            updateRecognitionSettingsUseCase = UpdateRecognitionSettingsUseCase(repo),
            exportInventoryCsvUseCase = ExportInventoryCsvUseCase(repo),
            manageFallbackApiKeyUseCase = ManageFallbackApiKeyUseCase(keyRepo),
        )

        val mensagens = mutableListOf<String>()
        val job = launch { vm.eventos.collect { mensagens += it } }

        vm.alternarConsentimento(true)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(repo.settingsFlow.value.lowConfidenceFallbackConsent).isFalse()
        assertThat(mensagens.last()).contains("Ative o fallback")

        job.cancel()
    }

    @Test
    fun `deve emitir erro quando exportacao falha`() = runTest {
        val repo = FakeSettingsRepository().apply { shouldFailExport = true }
        val vm = SettingsViewModel(
            observeRecognitionSettingsUseCase = ObserveRecognitionSettingsUseCase(repo),
            updateRecognitionSettingsUseCase = UpdateRecognitionSettingsUseCase(repo),
            exportInventoryCsvUseCase = ExportInventoryCsvUseCase(repo),
            manageFallbackApiKeyUseCase = ManageFallbackApiKeyUseCase(keyRepo),
        )

        val mensagens = mutableListOf<String>()
        val job = launch { vm.eventos.collect { mensagens += it } }

        vm.exportarCsv("content://destino/export.csv")
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(mensagens.last()).contains("Falha ao exportar CSV")
        job.cancel()
    }

    @Test
    fun `deve salvar e remover api key sem expor o valor`() = runTest {
        val repo = FakeSettingsRepository()
        val vm = SettingsViewModel(
            observeRecognitionSettingsUseCase = ObserveRecognitionSettingsUseCase(repo),
            updateRecognitionSettingsUseCase = UpdateRecognitionSettingsUseCase(repo),
            exportInventoryCsvUseCase = ExportInventoryCsvUseCase(repo),
            manageFallbackApiKeyUseCase = ManageFallbackApiKeyUseCase(keyRepo),
        )

        // uiState é WhileSubscribed: precisa de alguém coletando, como a tela.
        val coleta = launch { vm.uiState.collect {} }

        vm.salvarApiKey("  chave-teste  ")
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(keyRepo.saved).isEqualTo("chave-teste")
        assertThat(vm.uiState.value.apiKeyConfigurada).isTrue()

        vm.removerApiKey()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(keyRepo.saved).isNull()
        assertThat(vm.uiState.value.apiKeyConfigurada).isFalse()
        coleta.cancel()
    }

    @Test
    fun `limite arrastado aparece na tela e so grava ao soltar`() = runTest {
        val repo = FakeSettingsRepository()
        val vm = SettingsViewModel(
            observeRecognitionSettingsUseCase = ObserveRecognitionSettingsUseCase(repo),
            updateRecognitionSettingsUseCase = UpdateRecognitionSettingsUseCase(repo),
            exportInventoryCsvUseCase = ExportInventoryCsvUseCase(repo),
            manageFallbackApiKeyUseCase = ManageFallbackApiKeyUseCase(keyRepo),
        )
        val coleta = launch { vm.uiState.collect {} }
        dispatcher.scheduler.advanceUntilIdle()

        vm.moverLimite(75)
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(vm.uiState.value.limiteAprovacao).isEqualTo(75)
        assertThat(repo.settingsFlow.value.autoApproveThreshold).isNotEqualTo(75)

        vm.salvarLimite()
        dispatcher.scheduler.advanceUntilIdle()
        assertThat(repo.settingsFlow.value.autoApproveThreshold).isEqualTo(75)
        assertThat(vm.uiState.value.limiteAprovacao).isEqualTo(75)
        coleta.cancel()
    }

    @Test
    fun `nao salva api key vazia`() = runTest {
        val result = ManageFallbackApiKeyUseCase(keyRepo).save("   ")
        assertThat(result.isFailure).isTrue()
        assertThat(keyRepo.saved).isNull()
    }

    private class FakeApiKeyRepository : FallbackApiKeyRepository {
        val hasKey = MutableStateFlow(false)
        var saved: String? = null

        override fun observeHasKey(): Flow<Boolean> = hasKey

        override suspend fun saveKey(apiKey: String) {
            saved = apiKey
            hasKey.value = true
        }

        override suspend fun clearKey() {
            saved = null
            hasKey.value = false
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        val settingsFlow = MutableStateFlow(RecognitionSettings())
        var shouldFailExport = false

        override fun observeRecognitionSettings(): Flow<RecognitionSettings> = settingsFlow

        override suspend fun updateRecognitionSettings(settings: RecognitionSettings) {
            settingsFlow.value = settings
        }

        override suspend fun setAutoApproveThreshold(value: Int) {
            settingsFlow.value = settingsFlow.value.copy(autoApproveThreshold = value)
        }

        override suspend fun exportInventoryCsv(destinationUri: String): Result<String> {
            return if (shouldFailExport) Result.failure(IllegalStateException("erro de disco"))
            else Result.success("/tmp/export.csv")
        }
    }
}
