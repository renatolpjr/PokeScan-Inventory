package br.com.pokescan.inventory.data.recognition

import android.util.Log
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import br.com.pokescan.inventory.domain.inventory.logging.NoOpAppLogger
import br.com.pokescan.inventory.domain.inventory.RecognitionStage
import br.com.pokescan.inventory.domain.inventory.StageRecognitionResult
import br.com.pokescan.inventory.domain.recognition.CardRecognitionEngine
import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import br.com.pokescan.inventory.domain.recognition.model.RecognitionResult
import kotlinx.coroutines.flow.first
import java.util.Locale
import javax.inject.Inject

class EngineRecognitionStage @Inject constructor(
    private val cardRecognitionEngine: CardRecognitionEngine,
    private val settingsDataStore: SettingsDataStore,
    private val logger: AppLogger = NoOpAppLogger,
) : RecognitionStage {

    override suspend fun recognize(uri: String, batchId: String): StageRecognitionResult {
        val language = settingsDataStore.catalogSettings.first().catalogLanguage
        val threshold = settingsDataStore.recognitionSettings.first().autoApproveThreshold
        val result = cardRecognitionEngine.recognize(
            RecognitionInput(
                uri = uri,
                batchId = batchId,
                language = language,
                availableLanguages = CatalogLanguages.PRIMARY_CATALOGS.toSet(),
                autoApproveThreshold = threshold,
            ),
        )

        // Diagnóstico (Logcat, tag "PokeScanRecognition"): o que foi lido e por que deu o resultado.
        val descricao = describe(uri, result)
        Log.i(TAG, descricao)
        logger.log(
            level = when {
                result.bestTcgdexId == null -> LogLevel.ERRO
                result.reviewStatus == ReviewStatus.AUTO_APPROVED -> LogLevel.INFO
                else -> LogLevel.AVISO
            },
            type = LogType.RECONHECIMENTO,
            title = uri.substringAfterLast('/'),
            message = when {
                result.bestTcgdexId == null -> "Não identificada: ${result.diagnosis?.issue?.name ?: "sem candidatas"}"
                result.reviewStatus == ReviewStatus.AUTO_APPROVED ->
                    "Identificada: ${result.bestTcgdexId} (${result.confidenceScore}%, limite $threshold%)"
                else -> "Para revisão: ${result.bestTcgdexId} (${result.confidenceScore}%, limite $threshold%)" +
                    (result.diagnosis?.let { " · ${it.issue.name}" } ?: "")
            },
            detail = "$descricao limite_aprovacao=$threshold",
            tcgdexId = result.bestTcgdexId,
        )

        return StageRecognitionResult(
            tcgdexId = result.bestTcgdexId,
            confidenceScore = result.confidenceScore,
            reviewStatus = result.reviewStatus,
            topCandidateIds = result.topCandidates.map { it.tcgdexId },
            language = result.language,
            diagnosis = result.diagnosis,
            printedNumber = result.ocrFields.cardNumber,
            printedTotal = result.ocrFields.cardTotal,
            printedRarity = result.ocrFields.rarityCode,
        )
    }

    internal companion object {
        const val TAG = "PokeScanRecognition"

        /**
         * Uma linha por foto: recorte (estratégia e área), quanto o OCR leu (linhas/caracteres,
         * escrita, erro do ML Kit), campos extraídos, decisão e motivo.
         */
        fun describe(uri: String, result: RecognitionResult): String {
            val f = result.ocrFields
            val recorte = when (result.preprocessPath) {
                PreprocessPath.PERSPECTIVE_WARP -> "QUADRILATERO"
                PreprocessPath.MIN_AREA_RECT_WARP -> "RETANGULO_MIN"
                PreprocessPath.CENTER_CROP_FALLBACK -> "CROP_CENTRAL"
                null -> "-"
            }
            val area = result.cropAreaRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "-"
            return "foto=${uri.substringAfterLast('/')} " +
                "recorte=$recorte area=$area alt=${if (result.usedAlternativeCrop) "sim" else "nao"} " +
                "ocr_linhas=${f.lineCount} ocr_chars=${f.charCount} escrita=${f.detectedScript ?: "-"} " +
                "ocr_erro=${f.ocrError ?: "-"} rodape=${if (f.footerMatched) "OK" else "-"} " +
                "rodape_roi=${result.footerRoiVariant ?: "-"} nome_roi=${if (result.nameFromRoi) "sim" else "nao"} " +
                "sigla=${f.setCode} idioma_rodape=${f.languageCode} num=${f.cardNumber}/${f.cardTotal} " +
                "raridade=${f.rarityCode ?: "-"} nome=${f.cardName} hp=${f.hp} catalogo=${result.language} candidatas=${result.topCandidates.size} " +
                "melhor=${result.bestTcgdexId} conf=${result.confidenceScore} status=${result.reviewStatus} " +
                "motivo=${result.diagnosis?.encode() ?: "-"} tempos=${result.stageTimingsMs} " +
                "texto_rodape=\"${f.footerText?.replace('"', '\'') ?: "-"}\""
        }
    }
}
