package br.com.pokescan.inventory.feature.settings.ui

import br.com.pokescan.inventory.core.model.RecognitionSettings
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import br.com.pokescan.inventory.domain.inventory.ExportInventoryCsvUseCase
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
        )

        val mensagens = mutableListOf<String>()
        val job = launch { vm.eventos.collect { mensagens += it } }

        vm.exportarCsv()
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(mensagens.last()).contains("Falha ao exportar CSV")
        job.cancel()
    }

    private class FakeSettingsRepository : SettingsRepository {
        val settingsFlow = MutableStateFlow(RecognitionSettings())
        var shouldFailExport = false

        override fun observeRecognitionSettings(): Flow<RecognitionSettings> = settingsFlow

        override suspend fun updateRecognitionSettings(settings: RecognitionSettings) {
            settingsFlow.value = settings
        }

        override suspend fun exportInventoryCsv(): Result<String> {
            return if (shouldFailExport) Result.failure(IllegalStateException("erro de disco"))
            else Result.success("/tmp/export.csv")
        }
    }
}
