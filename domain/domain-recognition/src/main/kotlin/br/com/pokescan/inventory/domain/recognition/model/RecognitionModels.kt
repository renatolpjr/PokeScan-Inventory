package br.com.pokescan.inventory.domain.recognition.model

import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.ReviewStatus

data class RecognitionInput(
    val uri: String,
    val batchId: String,
    /** Idioma do catálogo configurado (usado quando o rodapé da carta não indica o idioma). */
    val language: String = "pt",
    /** Catálogos disponíveis no aparelho: o idioma lido no rodapé só é usado se estiver aqui. */
    val availableLanguages: Set<String> = setOf("pt", "en", "ja", "zh-tw"),
    /** Confiança mínima (%) para aprovar sozinha (Ajustes; padrão 60). */
    val autoApproveThreshold: Int = 60,
)

/** Linha de texto do OCR com posição normalizada (0..1) na carta recortada. */
data class OcrLine(
    val text: String,
    val centerX: Float,
    val centerY: Float,
    val height: Float,
    /** Largura normalizada (0..1); 0 = desconhecida. */
    val width: Float = 0f,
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
    /** Diagnóstico do OCR: linhas e caracteres (sem espaços) lidos. */
    val lineCount: Int = 0,
    val charCount: Int = 0,
    /** Exceção do ML Kit (classe: mensagem), em vez de engolida em silêncio. */
    val ocrError: String? = null,
    /** Escrita detectada no texto: "ja" (kana) ou "zh" (só ideogramas); null = latina/indefinida. */
    val detectedScript: String? = null,
    /** Texto bruto da faixa do rodapé (para o diagnóstico nos Registros). */
    val footerText: String? = null,
    /** Raridade impressa depois da numeração ("SAR", "RR", "C"...). */
    val rarityCode: String? = null,
    /**
     * Linhas lidas com posição no recorte: a leitura do rodapé em alta resolução usa a linha da
     * numeração como âncora para recortar a região certa da foto original.
     */
    val lines: List<OcrLine> = emptyList(),
    /** Texto lido na releitura do rodapé em alta resolução quando ela não confirmou o rodapé (só diagnóstico). */
    val roiFooterText: String? = null,
) {
    /**
     * Leitura sem nada que identifique a carta: nem rodapé, nem número, nem nome, ou quase
     * nenhum texto. Dispara a segunda tentativa de OCR e o diagnóstico de "texto ilegível".
     */
    val isWeak: Boolean
        get() = ocrError != null || charCount in 1 until MIN_USEFUL_CHARS ||
            (!footerMatched && cardNumber == null && cardName == null && setCode == null)

    /** Quanto a leitura ajuda a identificar (para escolher entre duas tentativas de OCR). */
    val strength: Int
        get() = (if (footerMatched) 1000 else 0) + (if (cardNumber != null) 300 else 0) +
            (if (setCode != null) 200 else 0) + (if (cardName != null) 100 else 0) + charCount.coerceAtMost(99)

    companion object {
        const val MIN_USEFUL_CHARS = 12
    }
}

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
    /** Motivo quando não houve aprovação automática (null se aprovada). */
    val diagnosis: RecognitionDiagnosis? = null,
    /** Recorte usado no OCR final e a área da carta em relação à foto (0..1). */
    val preprocessPath: PreprocessPath? = null,
    val cropAreaRatio: Double? = null,
    /** O OCR do recorte principal foi fraco e o recorte alternativo (central) leu melhor. */
    val usedAlternativeCrop: Boolean = false,
    /** Como o rodapé foi completado pela leitura em alta resolução (ex.: "clahe"); null = não usada. */
    val footerRoiVariant: String? = null,
    /** O nome veio da releitura da faixa do nome (ROI do topo), não da carta inteira. */
    val nameFromRoi: Boolean = false,
)

enum class PreprocessPath {
    /** Quadrilátero da borda da carta (Canny + approxPolyDP) e correção de perspectiva. */
    PERSPECTIVE_WARP,

    /** Retângulo mínimo do maior contorno (dedos/capinha sobre a borda). */
    MIN_AREA_RECT_WARP,

    /** Bordas não encontradas: recorte central na proporção 63:88. */
    CENTER_CROP_FALLBACK,
}

data class CroppedCardImage(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val preprocessPath: PreprocessPath = PreprocessPath.CENTER_CROP_FALLBACK,
    /** Área do contorno escolhido em relação à foto (null no recorte central). */
    val areaRatio: Double? = null,
    /**
     * Segunda opção de recorte (o central) quando o principal veio de um contorno: se o contorno
     * for a moldura da ilustração (comum com reflexo do holo), o OCR do principal sai vazio.
     */
    val alternative: CroppedCardImage? = null,
    /** Onde este recorte está na foto original (para reler regiões em resolução máxima). */
    val source: SourceGeometry? = null,
)

/** Ponto em pixels da foto original, como gravada no arquivo (antes de aplicar o EXIF). */
data class RawPoint(val x: Double, val y: Double)

/**
 * Posição do recorte na foto original: [quad] são os cantos do recorte (superior esquerdo,
 * superior direito, inferior direito, inferior esquerdo) em pixels do arquivo, antes da rotação.
 * [exifOrientation] e [rotatedToPortrait] dizem como deixar a região em pé.
 */
data class SourceGeometry(
    val uri: String,
    val rawWidth: Int,
    val rawHeight: Int,
    val quad: List<RawPoint>,
    val exifOrientation: Int,
    val rotatedToPortrait: Boolean,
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
