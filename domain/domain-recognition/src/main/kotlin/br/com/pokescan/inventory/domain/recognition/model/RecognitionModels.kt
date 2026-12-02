package br.com.pokescan.inventory.domain.recognition.model

import br.com.pokescan.inventory.core.model.ReviewStatus

data class RecognitionInput(
    val uri: String,
    val batchId: String,
    val language: String = "pt-br",
)

data class OcrFields(
    val setCode: String? = null,
    val cardNumber: String? = null,
    val cardTotal: String? = null,
    val cardName: String? = null,
    val hp: String? = null,
)

enum class CandidateSource {
    OCR,
    VISUAL,
    FALLBACK,
}

data class Candidate(
    val tcgdexId: String,
    val score: Double,
    val ocrScore: Double,
    val visualScore: Double? = null,
    val source: CandidateSource,
)

data class RecognitionResult(
    val confidenceScore: Int,
    val bestTcgdexId: String?,
    val topCandidates: List<Candidate>,
    val ocrFields: OcrFields,
    val reviewStatus: ReviewStatus,
    val stageTimingsMs: Map<String, Long> = emptyMap(),
)

enum class PreprocessPath {
    PERSPECTIVE_WARP,
    CENTER_CROP_FALLBACK,
}

data class CroppedCardImage(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val preprocessPath: PreprocessPath = PreprocessPath.CENTER_CROP_FALLBACK,
)

data class CatalogCardCandidate(
    val tcgdexId: String,
    val name: String,
    val localId: String,
    val setId: String,
    val imageBaseUrl: String?,
    val rarity: String?,
)

data class FallbackSuggestion(
    val tcgdexId: String,
    val confidenceScore: Int,
    val rationale: String,
)
