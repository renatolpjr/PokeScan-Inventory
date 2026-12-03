package br.com.pokescan.inventory.domain.recognition.model

import br.com.pokescan.inventory.core.model.ReviewStatus

data class RecognitionInput(
    val uri: String,
    val batchId: String,
    /** Idioma do catálogo configurado (usado quando o rodapé da carta não indica o idioma). */
    val language: String = "pt",
    /** Catálogos disponíveis no aparelho: o idioma lido no rodapé só é usado se estiver aqui. */
    val availableLanguages: Set<String> = setOf("pt", "en", "ja", "zh-tw"),
)

/** Linha de texto do OCR com posição normalizada (0..1) na carta recortada. */
data class OcrLine(
    val text: String,
    val centerX: Float,
    val centerY: Float,
    val height: Float,
)

data class OcrFields(
    val setCode: String? = null,
    val cardNumber: String? = null,
    val cardTotal: String? = null,
    val cardName: String? = null,
    val hp: String? = null,
    /** Idioma impresso no rodapé (SV+), já no código da TCGdex: "en", "pt"... */
    val languageCode: String? = null,
    /** Marca de regulamentação (G, H, I...). */
    val regulationMark: String? = null,
    /** O rodapé completo foi lido (sigla + número/total): identificação direta. */
    val footerMatched: Boolean = false,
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
    /** Idioma do catálogo em que a carta foi procurada (o do rodapé, se lido). */
    val language: String? = null,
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
    /** Total impresso da coleção ("/198"), para conferir com o rodapé. */
    val printedTotal: Int? = null,
)

data class FallbackSuggestion(
    val tcgdexId: String,
    val confidenceScore: Int,
    val rationale: String,
)
