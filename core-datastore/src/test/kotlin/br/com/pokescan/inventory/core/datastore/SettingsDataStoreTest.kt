package br.com.pokescan.inventory.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.CatalogSettings
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.PriceFormat
import br.com.pokescan.inventory.core.model.ProductStatus
import br.com.pokescan.inventory.core.model.RecognitionSettings
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDataStoreTest {

    /** Pasta nova a cada teste: um caminho fixo guardava valores entre execuções (no Windows também). */
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `retorna padroes`() = runTest {
        val sut = newStore("defaults.preferences_pb")

        val export = sut.exportSettings.first()
        val catalog = sut.catalogSettings.first()
        val recognition = sut.recognitionSettings.first()

        assertThat(export.status).isEqualTo(ProductStatus.DRAFT)
        assertThat(export.stockMin).isEqualTo(2)
        assertThat(export.priceFormat).isEqualTo(PriceFormat.BR)
        assertThat(export.csvIncludeBom).isTrue()
        assertThat(export.csvMode).isEqualTo(CsvMode.COMPLETO)

        assertThat(catalog.catalogLanguage).isEqualTo("pt")
        assertThat(catalog.defaultCondition).isEqualTo(Condition.NM)
        assertThat(catalog.defaultCardVersion).isEqualTo(CardVersion.NORMAL)
        assertThat(catalog.defaultLanguage).isEqualTo("Português")
        assertThat(recognition.lowConfidenceFallbackEnabled).isFalse()
        assertThat(recognition.lowConfidenceFallbackConsent).isFalse()
    }

    @Test
    fun `limite de aprovacao automatica tem padrao 60 e fica entre 40 e 100`() = runTest {
        val sut = newStore("threshold.preferences_pb")
        assertThat(sut.recognitionSettings.first().autoApproveThreshold).isEqualTo(60)

        sut.setAutoApproveThreshold(75)
        assertThat(sut.recognitionSettings.first().autoApproveThreshold).isEqualTo(75)
        // Ligar/desligar o fallback não mexe no limite.
        sut.updateRecognitionSettings(RecognitionSettings(lowConfidenceFallbackEnabled = true))
        assertThat(sut.recognitionSettings.first().autoApproveThreshold).isEqualTo(75)

        sut.setAutoApproveThreshold(10)
        assertThat(sut.recognitionSettings.first().autoApproveThreshold).isEqualTo(40)
        sut.setAutoApproveThreshold(150)
        assertThat(sut.recognitionSettings.first().autoApproveThreshold).isEqualTo(100)
    }

    @Test
    fun `escreve e le configuracoes`() = runTest {
        val sut = newStore("write.preferences_pb")
        val exportSettings = ExportSettings(
            status = ProductStatus.ACTIVE,
            stockMin = 5,
            priceFormat = PriceFormat.US,
            csvIncludeBom = false,
            csvMode = CsvMode.COMPLETO,
        )
        val catalogSettings = CatalogSettings(
            catalogLanguage = "en",
            defaultCondition = Condition.EX,
            defaultCardVersion = CardVersion.HOLO,
            defaultLanguage = "English",
        )
        val recognitionSettings = RecognitionSettings(
            lowConfidenceFallbackEnabled = true,
            lowConfidenceFallbackConsent = true,
        )

        sut.updateExportSettings(exportSettings)
        sut.updateCatalogSettings(catalogSettings)
        sut.updateRecognitionSettings(recognitionSettings)

        assertThat(sut.exportSettings.first()).isEqualTo(exportSettings)
        assertThat(sut.catalogSettings.first()).isEqualTo(catalogSettings)
        assertThat(sut.recognitionSettings.first()).isEqualTo(recognitionSettings)
    }

    private fun newStore(fileName: String): SettingsDataStore {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.root.resolve(fileName) },
        )
        return SettingsDataStore(store)
    }
}
