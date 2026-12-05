package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.RecognitionIssue
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath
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

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b2", autoApproveThreshold = 85))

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

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b3", autoApproveThreshold = 85))

        assertThat(fallback.calls).isEqualTo(0)
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.confidenceScore).isLessThan(85)
    }

    @Test
    fun `nome igual com numero lido de outra carta vai para revisao`() = runTest {
        // Medicham M2a 207/193: só a Medicham da SV10 (054) apareceu; antes aprovava pelo nome.
        val engine = buildEngine(
            ocrFields = OcrFields(cardName = "Medicham", cardNumber = "207", cardTotal = "193"),
            catalogCandidates = listOf(CatalogCardCandidate("SV10-054", "Medicham", "054", "SV10", null, null)),
            visualScores = mapOf("SV10-054" to 0.95f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b9", autoApproveThreshold = 45))

        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.confidenceScore).isAtMost(60)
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

    @Test
    fun `carta chinesa sem catalogo zh-tw nao casa so pelo numero em outro idioma`() = runTest {
        // Pikachu chinês 036/103 (30 anos): antes casava com Pincurchin DLR 036/103 do catálogo pt.
        val requested = mutableListOf<String>()
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "036", cardTotal = "103", charCount = 40, detectedScript = "zh"),
            catalogCandidates = listOf(
                CatalogCardCandidate("me06-036", "Pincurchin", "036", "me06", null, null, printedTotal = 103),
            ),
            visualScores = mapOf("me06-036" to 0.5f),
            requestedLanguages = requested,
            syncedLanguages = setOf("pt", "en", "ja"),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c1", language = "pt"))

        assertThat(requested).isEmpty()
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.UNIDENTIFIED)
        assertThat(result.bestTcgdexId).isNull()
        assertThat(result.diagnosis)
            .isEqualTo(RecognitionDiagnosis(RecognitionIssue.CATALOGO_IDIOMA_AUSENTE, "zh-tw"))
    }

    @Test
    fun `escrita chinesa com catalogo zh-tw procura no catalogo chines`() = runTest {
        val requested = mutableListOf<String>()
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "246", cardTotal = "208", charCount = 60, detectedScript = "zh"),
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
            requestedLanguages = requested,
        )

        engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c2", language = "pt"))

        assertThat(requested).containsExactly("zh-tw")
    }

    @Test
    fun `total impresso diferente descarta a candidata que so bate no numero`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "036", cardTotal = "103", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("me06-036", "Pincurchin", "036", "me06", null, null, printedTotal = 141),
            ),
            visualScores = mapOf("me06-036" to 0.99f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c3"))

        assertThat(result.bestTcgdexId).isNull()
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.UNIDENTIFIED)
        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.SEM_CANDIDATAS)
        assertThat(result.diagnosis?.detail).isEqualTo("036/103")
    }

    @Test
    fun `sigla confirmando a colecao tolera total lido errado`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "CRI", cardNumber = "041", cardTotal = "088", footerMatched = true),
            catalogCandidates = listOf(
                CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, printedTotal = 86),
            ),
            visualScores = mapOf("me04-041" to 0.9f),
            printedCodeMap = mapOf("CRI" to "me04"),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c4"))

        assertThat(result.bestTcgdexId).isEqualTo("me04-041")
    }

    @Test
    fun `so o numero sem total nem sigla nunca aprova sozinho`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "065", charCount = 30),
            catalogCandidates = listOf(
                CatalogCardCandidate("me06-065", "Liepard", "065", "me06", null, null, printedTotal = 103),
            ),
            visualScores = mapOf("me06-065" to 1.0f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c5"))

        assertThat(result.bestTcgdexId).isEqualTo("me06-065")
        assertThat(result.confidenceScore).isAtMost(60)
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.BAIXA_CONFIANCA)
    }

    @Test
    fun `limite configurado decide a aprovacao automatica`() = runTest {
        // Sigla + nome confirmam a carta, mas a foto não parece com a imagem: confiança média.
        fun engine() = buildEngine(
            ocrFields = OcrFields(setCode = "sv02", cardNumber = "001", cardName = "Bulbasaur"),
            catalogCandidates = listOf(CatalogCardCandidate("sv02-001", "Bulbasaur", "001", "sv02", null, null)),
            visualScores = mapOf("sv02-001" to -0.20f),
        )
        val com60 = engine().recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "t1", autoApproveThreshold = 60))
        val com85 = engine().recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "t2", autoApproveThreshold = 85))

        assertThat(com60.confidenceScore).isEqualTo(com85.confidenceScore)
        assertThat(com60.confidenceScore).isIn(com.google.common.collect.Range.closedOpen(60, 85))
        assertThat(com60.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(com85.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
    }

    @Test
    fun `padrao novo aprova a partir de 60 por cento`() = runTest {
        assertThat(RecognitionInput(uri = "u", batchId = "b").autoApproveThreshold).isEqualTo(60)
    }

    @Test
    fun `so o numero nao aprova nem com limite baixo`() = runTest {
        for ((numero, total) in listOf("065" to null, "065" to "103")) {
            val engine = buildEngine(
                ocrFields = OcrFields(cardNumber = numero, cardTotal = total, charCount = 30),
                catalogCandidates = listOf(
                    CatalogCardCandidate("me06-065", "Liepard", "065", "me06", null, null, printedTotal = 103),
                ),
                visualScores = mapOf("me06-065" to 1.0f),
            )
            val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "t3", autoApproveThreshold = 40))
            assertThat(result.confidenceScore).isAtLeast(40)
            assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        }
    }

    @Test
    fun `numero e total sem sigla nem nome vao para revisao`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "58", cardTotal = "102", charCount = 30),
            catalogCandidates = listOf(
                CatalogCardCandidate("base1-58", "Pikachu", "58", "base1", null, null, printedTotal = 102),
            ),
            visualScores = mapOf("base1-58" to 1.0f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c6"))

        assertThat(result.bestTcgdexId).isEqualTo("base1-58")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.confidenceScore).isAtMost(80)
    }

    @Test
    fun `ocr vazio no recorte da borda tenta o recorte central`() = runTest {
        val alternative = CroppedCardImage(byteArrayOf(9), 100, 140, PreprocessPath.CENTER_CROP_FALLBACK)
        val primary = CroppedCardImage(byteArrayOf(1, 2, 3), 100, 140, PreprocessPath.PERSPECTIVE_WARP, 0.3, alternative)
        val good = OcrFields(setCode = "CRI", cardNumber = "041", cardTotal = "086", footerMatched = true, charCount = 200)
        val engine = buildEngine(
            ocrFields = OcrFields(),
            ocrByImage = { image -> if (image === alternative) good else OcrFields(lineCount = 0, charCount = 0) },
            preprocessed = primary,
            catalogCandidates = listOf(
                CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, printedTotal = 86),
            ),
            visualScores = emptyMap(),
            printedCodeMap = mapOf("CRI" to "me04"),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c7"))

        assertThat(result.usedAlternativeCrop).isTrue()
        assertThat(result.bestTcgdexId).isEqualTo("me04-041")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(result.diagnosis).isNull()
    }

    @Test
    fun `nada legivel em nenhum recorte vira texto ilegivel`() = runTest {
        val alternative = CroppedCardImage(byteArrayOf(9), 100, 140, PreprocessPath.CENTER_CROP_FALLBACK)
        val primary = CroppedCardImage(byteArrayOf(1, 2, 3), 100, 140, PreprocessPath.MIN_AREA_RECT_WARP, 0.4, alternative)
        val engine = buildEngine(
            ocrFields = OcrFields(lineCount = 1, charCount = 3),
            preprocessed = primary,
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c8"))

        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.UNIDENTIFIED)
        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.TEXTO_ILEGIVEL)
    }

    @Test
    fun `sem bordas encontradas e sem texto vira recorte falhou`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(),
            preprocessed = CroppedCardImage(byteArrayOf(1, 2, 3), 100, 140, PreprocessPath.CENTER_CROP_FALLBACK),
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c9"))

        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.RECORTE_FALHOU)
    }

    @Test
    fun `erro do ml kit conta como texto ilegivel`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(ocrError = "MlKitException: modelo indisponível"),
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c10"))

        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.TEXTO_ILEGIVEL)
    }

    @Test
    fun `sigla lida sem colecao no catalogo pede sincronizar a colecao`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "XYZ", cardNumber = "010", cardTotal = "090", footerMatched = true, charCount = 80),
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c11"))

        assertThat(result.diagnosis).isEqualTo(RecognitionDiagnosis(RecognitionIssue.COLECAO_NAO_SINCRONIZADA, "XYZ"))
    }

    @Test
    fun `aprovada automaticamente nao tem motivo`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "sv01", cardNumber = "125", cardName = "Pikachu"),
            catalogCandidates = listOf(CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null)),
            visualScores = mapOf("sv01-125" to 0.98f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c12"))

        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.AUTO_APPROVED)
        assertThat(result.diagnosis).isNull()
    }

    @Test
    fun `rodape relido em alta resolucao confirma a carta e aprova`() = runTest {
        val refiner = object : FooterRefiner {
            var calls = 0
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading {
                calls++
                return FooterReading(
                    OcrFields(setCode = "CRI", languageCode = "en", cardNumber = "041", cardTotal = "086", footerMatched = true),
                    variant = "clahe",
                )
            }
        }
        val engine = buildEngine(
            // A carta inteira leu o número, mas a sigla saiu torta ("CR1") e o rodapé não casou.
            ocrFields = OcrFields(cardNumber = "041", cardTotal = "086", cardName = "Gourgeist ex", charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, 86)),
            visualScores = mapOf("me04-041" to 0.9f),
            printedCodeMap = mapOf("CRI" to "me04"),
            footerRefiner = refiner,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(refiner.calls).isEqualTo(1)
        assertThat(result.footerRoiVariant).isEqualTo("clahe")
        assertThat(result.ocrFields.footerMatched).isTrue()
        assertThat(result.ocrFields.setCode).isEqualTo("CRI")
        assertThat(result.ocrFields.cardName).isEqualTo("Gourgeist ex")
        assertThat(result.language).isEqualTo("en")
        assertThat(result.bestTcgdexId).isEqualTo("me04-041")
        assertThat(result.stageTimingsMs).containsKey("footer_roi")
    }

    @Test
    fun `rodape ja confirmado nao rele em alta resolucao`() = runTest {
        var calls = 0
        val refiner = object : FooterRefiner {
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading? {
                calls++
                return null
            }
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "CRI", cardNumber = "041", cardTotal = "086", footerMatched = true, charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, 86)),
            visualScores = mapOf("me04-041" to 0.9f),
            printedCodeMap = mapOf("CRI" to "me04"),
            footerRefiner = refiner,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(calls).isEqualTo(0)
        assertThat(result.footerRoiVariant).isNull()
    }

    @Test
    fun `falha na releitura do rodape nao derruba o reconhecimento`() = runTest {
        val refiner = object : FooterRefiner {
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading? =
                error("decodeRegion falhou")
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "sv01", cardNumber = "125", cardName = "Pikachu", charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null)),
            visualScores = mapOf("sv01-125" to 0.98f),
            footerRefiner = refiner,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(result.bestTcgdexId).isEqualTo("sv01-125")
        assertThat(result.footerRoiVariant).isNull()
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
        syncedLanguages: Set<String>? = null,
        preprocessed: CroppedCardImage = CroppedCardImage(byteArrayOf(1, 2, 3), 100, 100),
        ocrByImage: ((CroppedCardImage) -> OcrFields)? = null,
        footerRefiner: FooterRefiner = NoOpFooterRefiner,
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
                override suspend fun preprocess(input: RecognitionInput): CroppedCardImage = preprocessed
            },
            ocrExtractor = object : OcrExtractor {
                override suspend fun extract(image: CroppedCardImage, language: String): OcrFields =
                    ocrByImage?.invoke(image) ?: ocrFields
            },
            catalog = object : CandidateCatalog {
                override suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate> {
                    requestedLanguages += language
                    return catalogCandidates
                }

                override suspend fun resolveSetId(printedCode: String?): String? = printedCodeMap[printedCode]

                override suspend fun hasCatalog(language: String): Boolean =
                    syncedLanguages?.contains(language) ?: true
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
            footerRefiner = footerRefiner,
        )
    }

    class RecordingFallbackProvider {
        var calls: Int = 0
    }
}
