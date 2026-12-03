package br.com.pokescan.inventory.data.recognition

import android.util.Log
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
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
                availableLanguages = CatalogLanguages.PRIMARY_CATALOGS.toSet(),
            ),
        )

        // Diagnóstico (Logcat, tag "PokeScanRecognition"): o que foi lido e por que deu o resultado.
        val f = result.ocrFields
        Log.i(
            TAG,
            "foto=${uri.substringAfterLast('/')} rodape=${if (f.footerMatched) "OK" else "-"} " +
                "sigla=${f.setCode} idioma_rodape=${f.languageCode} num=${f.cardNumber}/${f.cardTotal} " +
                "nome=${f.cardName} hp=${f.hp} catalogo=${result.language} candidatas=${result.topCandidates.size} " +
                "melhor=${result.bestTcgdexId} conf=${result.confidenceScore} status=${result.reviewStatus} " +
                "tempos=${result.stageTimingsMs}",
        )

        return StageRecognitionResult(
            tcgdexId = result.bestTcgdexId,
            confidenceScore = result.confidenceScore,
            reviewStatus = result.reviewStatus,
            topCandidateIds = result.topCandidates.map { it.tcgdexId },
            language = result.language,
        )
    }

    private companion object {
        const val TAG = "PokeScanRecognition"
    }
}
