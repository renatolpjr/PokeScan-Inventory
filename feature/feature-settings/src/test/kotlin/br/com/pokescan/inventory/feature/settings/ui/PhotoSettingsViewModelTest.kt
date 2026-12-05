package br.com.pokescan.inventory.feature.settings.ui

import br.com.pokescan.inventory.core.model.RecognitionSettings
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import br.com.pokescan.inventory.domain.inventory.photos.ItemPhotoOrganizer
import br.com.pokescan.inventory.domain.inventory.photos.ManagePhotoOrganizationUseCase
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
class PhotoSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeSettings()
    private val organizer = CountingOrganizer(moved = 13)
    private val vm by lazy { PhotoSettingsViewModel(ManagePhotoOrganizationUseCase(settings, organizer)) }

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `ligar a opcao organiza as fotos existentes e informa quantas`() = runTest {
        settings.organize.value = false
        val mensagens = mutableListOf<String>()
        val job = launch { vm.eventos.collect { mensagens += it } }
        val estado = launch { vm.organizarAtivo.collect {} }

        vm.alternar(true)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(settings.organize.value).isTrue()
        assertThat(vm.organizarAtivo.value).isTrue()
        assertThat(organizer.calls).isEqualTo(1)
        assertThat(mensagens.single()).startsWith("13 fotos levadas para Imagens/PokeScan")
        job.cancel()
        estado.cancel()
    }

    @Test
    fun `desligar nao mexe nas fotos`() = runTest {
        val mensagens = mutableListOf<String>()
        val job = launch { vm.eventos.collect { mensagens += it } }

        vm.alternar(false)
        dispatcher.scheduler.advanceUntilIdle()

        assertThat(settings.organize.value).isFalse()
        assertThat(organizer.calls).isEqualTo(0)
        assertThat(mensagens.single()).contains("continuam em Imagens/PokeScan")
        job.cancel()
    }

    private class CountingOrganizer(private val moved: Int) : ItemPhotoOrganizer {
        var calls = 0
        override suspend fun organizeItem(itemId: String) = Unit
        override suspend fun organizeAfterSave(item: ScannedCardItem, remainingId: String) = Unit
        override suspend fun organizeAll(): Int {
            calls++
            return moved
        }
    }

    private class FakeSettings : SettingsRepository {
        val organize = MutableStateFlow(true)
        override fun observeOrganizePhotosBySku(): Flow<Boolean> = organize
        override suspend fun setOrganizePhotosBySku(enabled: Boolean) {
            organize.value = enabled
        }
        override fun observeRecognitionSettings(): Flow<RecognitionSettings> = MutableStateFlow(RecognitionSettings())
        override suspend fun updateRecognitionSettings(settings: RecognitionSettings) = Unit
        override suspend fun exportInventoryCsv(destinationUri: String): Result<String> = Result.success("x.csv")
    }
}
