package br.com.pokescan.inventory.data.recognition

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.recognition.CardRecognitionEngine
import br.com.pokescan.inventory.domain.recognition.model.Candidate
import br.com.pokescan.inventory.domain.recognition.model.CandidateSource
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import br.com.pokescan.inventory.domain.recognition.model.RecognitionResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EngineRecognitionStageTest {

    /** Pasta nova a cada teste: um caminho fixo guardava valores entre execuções (no Windows também). */
    @get:Rule
    val tempFolder = TemporaryFolder()


    @Test
    fun `adapta resultado do motor para StageRecognitionResult`() = runTest {
        val settingsStore = newSettingsStore("recognition-stage.preferences_pb")
        settingsStore.updateCatalogSettings(
            br.com.pokescan.inventory.core.model.CatalogSettings(catalogLanguage = "en"),
        )

        val stage = EngineRecognitionStage(
            cardRecognitionEngine = object : CardRecognitionEngine {
                override suspend fun recognize(input: RecognitionInput): RecognitionResult {
                    assertThat(input.language).isEqualTo("en")
                    return RecognitionResult(
                        confidenceScore = 88,
                        bestTcgdexId = "sv01-125",
                        topCandidates = listOf(
                            Candidate("sv01-125", 0.88, 0.9, 0.85, CandidateSource.VISUAL),
                            Candidate("sv01-124", 0.6, 0.7, 0.4, CandidateSource.OCR),
                        ),
                        ocrFields = OcrFields(cardNumber = "125"),
                        reviewStatus = ReviewStatus.AUTO_APPROVED,
                    )
                }
            },
            settingsDataStore = settingsStore,
        )

        val result = stage.recognize(uri = "file:///tmp/a.jpg", batchId = "b1")

        assertThat(result.tcgdexId).isEqualTo("sv01-125")
        assertThat(result.confidenceScore).isEqualTo(88)
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(result.topCandidateIds).containsExactly("sv01-125", "sv01-124").inOrder()
    }

    private fun newSettingsStore(fileName: String): SettingsDataStore {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.root.resolve(fileName) },
        )
        return SettingsDataStore(store)
    }
}
