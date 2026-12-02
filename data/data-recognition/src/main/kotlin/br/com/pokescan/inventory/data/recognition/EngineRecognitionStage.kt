package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.inventory.RecognitionStage
import br.com.pokescan.inventory.domain.inventory.StageRecognitionResult
import br.com.pokescan.inventory.domain.recognition.CardRecognitionEngine
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class EngineRecognitionStage @Inject constructor(
    private val cardRecognitionEngine: CardRecognitionEngine,
    private val settingsDataStore: SettingsDataStore,
) : RecognitionStage {

    override suspend fun recognize(uri: String, batchId: String): StageRecognitionResult {
        val language = settingsDataStore.catalogSettings.first().catalogLanguage
        val result = cardRecognitionEngine.recognize(
            RecognitionInput(
                uri = uri,
                batchId = batchId,
                language = language,
            ),
        )

        return StageRecognitionResult(
            tcgdexId = result.bestTcgdexId,
            confidenceScore = result.confidenceScore,
            reviewStatus = result.reviewStatus,
            topCandidateIds = result.topCandidates.map { it.tcgdexId },
        )
    }
}
