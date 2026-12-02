package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import br.com.pokescan.inventory.domain.recognition.model.RecognitionResult

interface CardPreprocessor {
    suspend fun preprocess(input: RecognitionInput): CroppedCardImage?
}

interface OcrExtractor {
    suspend fun extract(image: CroppedCardImage, language: String): OcrFields
}

interface CandidateCatalog {
    suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate>

    /** Traduz o código impresso (ex.: `SVI`) para o `set.id` da TCGdex (ex.: `sv01`). */
    suspend fun resolveSetId(printedCode: String?): String? = null
}

interface VisualEmbedder {
    suspend fun embed(imageBytes: ByteArray): FloatArray
}

interface CandidateImageProvider {
    suspend fun getLowResImageBytes(tcgdexId: String, language: String): ByteArray?
}

interface VisionFallbackProvider {
    val id: String
    suspend fun isConfigured(): Boolean
    suspend fun refine(
        croppedCardImage: ByteArray,
        hint: OcrFields,
        currentCandidates: List<CatalogCardCandidate>,
    ): FallbackSuggestion?
}

interface RecognitionPrivacyPolicy {
    suspend fun canSendLowConfidenceImages(): Boolean
}

interface CardRecognitionEngine {
    suspend fun recognize(input: RecognitionInput): RecognitionResult
}
