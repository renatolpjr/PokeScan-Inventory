package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultCardRecognitionEngineTest {

    @Test
    fun `retorna auto approved quando melhor candidato acima de 85`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "sv01", cardNumber = "125", cardName = "Pikachu"),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null),
                CatalogCardCandidate("sv01-124", "Raichu", "124", "sv01", null, null),
            ),
            visualScores = mapOf("sv01-125" to 0.98f, "sv01-124" to 0.10f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(result.bestTcgdexId).isEqualTo("sv01-125")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(result.confidenceScore).isAtLeast(85)
        assertThat(result.topCandidates).hasSize(2)
    }

    @Test
    fun `aciona fallback somente em baixa confianca com consentimento`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "sv02", cardNumber = "001", cardName = "Bulbasaur"),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv02-001", "Bulbasaur", "001", "sv02", null, null),
            ),
            visualScores = mapOf("sv02-001" to -0.20f),
            fallbackSuggestion = FallbackSuggestion("sv02-001", 91, "fallback"),
            consent = true,
            fallbackConfigured = true,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b2"))

        assertThat(result.confidenceScore).isEqualTo(91)
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
    }

    @Test
    fun `nao envia para fallback sem consentimento lgpd`() = runTest {
        val fallback = RecordingFallbackProvider()
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "sv02", cardNumber = "001", cardName = "Bulbasaur"),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv02-001", "Bulbasaur", "001", "sv02", null, null),
            ),
            visualScores = mapOf("sv02-001" to -0.20f),
            fallbackSuggestion = FallbackSuggestion("sv02-001", 99, "fallback"),
            consent = false,
            fallbackProvider = fallback,
            fallbackConfigured = true,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b3"))

        assertThat(fallback.calls).isEqualTo(0)
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.confidenceScore).isLessThan(85)
    }

    @Test
    fun `codigo impresso lido pelo OCR casa com set id resolvido`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "SVI", cardNumber = "125", cardName = "Pikachu"),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null),
            ),
            visualScores = mapOf("sv01-125" to 0.98f),
            printedCodeMap = mapOf("SVI" to "sv01"),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b4"))

        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(result.confidenceScore).isAtLeast(85)
    }

    @Test
    fun `rodape com idioma usa o catalogo dele e confirma a carta direto`() = runTest {
        val requested = mutableListOf<String>()
        val engine = buildEngine(
            ocrFields = OcrFields(
                setCode = "CRI",
                cardNumber = "041",
                cardTotal = "086",
                cardName = "Gourgeist ex",
                languageCode = "en",
                footerMatched = true,
            ),
            catalogCandidates = listOf(
                CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, printedTotal = 86),
            ),
            // Foto ruim: o desempate visual sozinho não aprovaria.
            visualScores = mapOf("me04-041" to 0.3f),
            printedCodeMap = mapOf("CRI" to "me04"),
            requestedLanguages = requested,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b5", language = "pt"))

        assertThat(requested).containsExactly("en")
        assertThat(result.language).isEqualTo("en")
        assertThat(result.bestTcgdexId).isEqualTo("me04-041")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
    }

    @Test
    fun `idioma do rodape indisponivel comeca pelo configurado e tenta os outros catalogos`() = runTest {
        val requested = mutableListOf<String>()
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "SVI", cardNumber = "012", languageCode = "fr", footerMatched = true),
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
            requestedLanguages = requested,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b6", language = "pt"))

        // "fr" não está no aparelho: começa pelo configurado e, sem achar a coleção, tenta os demais.
        assertThat(requested.first()).isEqualTo("pt")
        assertThat(requested).containsExactly("pt", "en", "ja", "zh-tw")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.UNIDENTIFIED)
    }

    private fun buildEngine(
        ocrFields: OcrFields,
        catalogCandidates: List<CatalogCardCandidate>,
        visualScores: Map<String, Float>,
        fallbackSuggestion: FallbackSuggestion? = null,
        consent: Boolean = true,
        fallbackProvider: RecordingFallbackProvider = RecordingFallbackProvider(),
        fallbackConfigured: Boolean = false,
        printedCodeMap: Map<String, String> = emptyMap(),
        requestedLanguages: MutableList<String> = mutableListOf(),
    ): DefaultCardRecognitionEngine {
        val provider = object : VisionFallbackProvider {
            override val id: String = "test"

            override suspend fun isConfigured(): Boolean = fallbackConfigured

            override suspend fun refine(
                croppedCardImage: ByteArray,
                hint: OcrFields,
                currentCandidates: List<CatalogCardCandidate>,
            ): FallbackSuggestion? {
                fallbackProvider.calls += 1
                return fallbackSuggestion
            }
        }

        return DefaultCardRecognitionEngine(
            preprocessor = object : CardPreprocessor {
                override suspend fun preprocess(input: RecognitionInput): CroppedCardImage =
                    CroppedCardImage(byteArrayOf(1, 2, 3), 100, 100)
            },
            ocrExtractor = object : OcrExtractor {
                override suspend fun extract(image: CroppedCardImage, language: String): OcrFields = ocrFields
            },
            catalog = object : CandidateCatalog {
                override suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate> {
                    requestedLanguages += language
                    return catalogCandidates
                }

                override suspend fun resolveSetId(printedCode: String?): String? = printedCodeMap[printedCode]
            },
            visualEmbedder = object : VisualEmbedder {
                override suspend fun embed(imageBytes: ByteArray): FloatArray {
                    if (imageBytes.contentEquals(byteArrayOf(1, 2, 3))) {
                        return floatArrayOf(1f, 0f)
                    }
                    val key = imageBytes.decodeToString()
                    val similarity = (visualScores[key] ?: 0.95f).coerceIn(-1f, 1f)
                    val y = kotlin.math.sqrt((1f - (similarity * similarity)).coerceAtLeast(0f))
                    return floatArrayOf(similarity, y)
                }
            },
            candidateImageProvider = object : CandidateImageProvider {
                override suspend fun getLowResImageBytes(tcgdexId: String, language: String): ByteArray =
                    tcgdexId.toByteArray()
            },
            fallbackProvider = provider,
            privacyPolicy = object : RecognitionPrivacyPolicy {
                override suspend fun canSendLowConfidenceImages(): Boolean = consent
            },
            clockProvider = object : ClockProvider {
                private var now = 1_000L
                override fun now(): Long = now++
            },
        )
    }

    class RecordingFallbackProvider {
        var calls: Int = 0
    }
}
