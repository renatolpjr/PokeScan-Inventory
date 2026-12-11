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
    fun `total lido com o 1 trocado por 0 nao descarta a colecao de 71 cartas`() = runTest {
        // Caso real: rodapé "012/071" lido "012/070". A coleção de 71 cartas continua candidata,
        // mas o total só parecido não confirma a carta: vai para revisão.
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "012", cardTotal = "070", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv2p-012", "Lechonk", "012", "sv2p", null, null, printedTotal = 71),
            ),
            visualScores = mapOf("sv2p-012" to 0.99f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c71"))

        assertThat(result.bestTcgdexId).isEqualTo("sv2p-012")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
        assertThat(result.confidenceScore).isAtMost(60)
    }

    @Test
    fun `com fotos iguais a colecao do total exato fica na frente da vizinha`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "012", cardTotal = "070", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv2p-012", "Lechonk", "012", "sv2p", null, null, printedTotal = 71),
                CatalogCardCandidate("dm-012", "Charmander", "012", "dm", null, null, printedTotal = 70),
            ),
            visualScores = mapOf("sv2p-012" to 0.9f, "dm-012" to 0.9f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c70"))

        assertThat(result.topCandidates.map { it.tcgdexId }).containsExactly("dm-012", "sv2p-012").inOrder()
    }

    @Test
    fun `foto da colecao de 71 ganha da de 70 mesmo com o total lido 070`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "012", cardTotal = "070", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("dm-012", "Charmander", "012", "dm", null, null, printedTotal = 70),
                CatalogCardCandidate("sv2p-012", "Lechonk", "012", "sv2p", null, null, printedTotal = 71),
            ),
            visualScores = mapOf("sv2p-012" to 0.95f, "dm-012" to 0.6f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c7071"))

        assertThat(result.bestTcgdexId).isEqualTo("sv2p-012")
    }

    @Test
    fun `117 barra 106 lido 017 barra 106 a foto escolhe a secreta e vai para revisao`() = runTest {
        // Caso real: PCG4 117/106 (SKU PCG4-017...) lido como 017/106.
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "017", cardTotal = "106", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("PCG4-17", "Pidgeot", "17", "PCG4", null, null, printedTotal = 106),
                CatalogCardCandidate("PCG4-117", "Charizard", "117", "PCG4", null, null, printedTotal = 106),
            ),
            visualScores = mapOf("PCG4-17" to 0.55f, "PCG4-117" to 0.95f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c117"))

        assertThat(result.bestTcgdexId).isEqualTo("PCG4-117")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
    }

    @Test
    fun `sigla e numero batendo nao aprovam se a carta de numero vizinho parece muito mais com a foto`() = runTest {
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "SVI", cardNumber = "017", cardTotal = "198", footerMatched = true),
            catalogCandidates = listOf(
                CatalogCardCandidate("sv01-017", "Pidgeot", "017", "sv01", null, null, printedTotal = 198),
                CatalogCardCandidate("sv01-117", "Charizard", "117", "sv01", null, null, printedTotal = 198),
            ),
            visualScores = mapOf("sv01-017" to 0.4f, "sv01-117" to 0.95f),
            printedCodeMap = mapOf("SVI" to "sv01"),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c017"))

        assertThat(result.topCandidates.map { it.tcgdexId }).contains("sv01-117")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
    }

    @Test
    fun `nome japones lido escolhe a carta mesmo com o numero errado e vai para revisao`() = runTest {
        // Caso real: ナマケロ SV8 117/106 lido "D17/106"; antes o nome japonês virava texto vazio.
        val engine = buildEngine(
            ocrFields = OcrFields(cardNumber = "17", cardTotal = "106", cardName = "ナマケロ", charCount = 40),
            catalogCandidates = listOf(
                CatalogCardCandidate("PCG4-017", "猟犬", "017", "PCG4", null, null, printedTotal = 106),
                CatalogCardCandidate("SV8-017", "ホゲータ", "017", "SV8", null, null, printedTotal = 106),
                CatalogCardCandidate("SV8-117", "ナマケロ", "117", "SV8", null, null, printedTotal = 106),
            ),
            visualScores = mapOf("PCG4-017" to 0.6f, "SV8-017" to 0.6f, "SV8-117" to 0.6f),
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "ja117"))

        assertThat(result.bestTcgdexId).isEqualTo("SV8-117")
        assertThat(result.reviewStatus).isEqualTo(ReviewStatus.NEEDS_REVIEW)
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
    fun `texto ilegivel mostra o que foi lido no rodape e na releitura`() = runTest {
        val primary = CroppedCardImage(byteArrayOf(1, 2, 3), 100, 140, PreprocessPath.MIN_AREA_RECT_WARP, 0.4)
        val engine = buildEngine(
            ocrFields = OcrFields(lineCount = 1, charCount = 3, footerText = "Ax2 lus-Tomokazo  Koaiyo"),
            preprocessed = primary,
            catalogCandidates = emptyList(),
            visualScores = emptyMap(),
            footerRefiner = object : FooterRefiner {
                override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String) =
                    FooterReading(OcrFields(footerText = "S120 E TOIT2 AR"), "texto")
            },
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "c11"))

        assertThat(result.diagnosis?.issue).isEqualTo(RecognitionIssue.TEXTO_ILEGIVEL)
        val detail = result.diagnosis?.detail.orEmpty()
        assertThat(detail).contains("rodapé \"Ax2 lus-Tomokazo Koaiyo\"")
        assertThat(detail).contains("releitura do rodapé \"S120 E TOIT2 AR\"")
        // A leitura só de texto não vira sigla nem número.
        assertThat(result.ocrFields.setCode).isNull()
        assertThat(result.ocrFields.cardNumber).isNull()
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
    fun `rodape confirmado com sigla fora do catalogo e relido e a ROI corrige a sigla`() = runTest {
        var calls = 0
        val refiner = object : FooterRefiner {
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading {
                calls++
                // Caso real do emulador: carta inteira leu "OMI 074/063"; a ROI ampliada leu "M1L".
                return FooterReading(
                    OcrFields(setCode = "M1L", cardNumber = "074", cardTotal = "063", footerMatched = true),
                    variant = "nitida",
                )
            }
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "OMI", cardNumber = "074", cardTotal = "063", footerMatched = true, charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("M1L-074", "Pikachu", "074", "M1L", null, null, 63)),
            visualScores = mapOf("M1L-074" to 0.9f),
            footerRefiner = refiner,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(calls).isEqualTo(1)
        assertThat(result.footerRoiVariant).isEqualTo("nitida")
        assertThat(result.ocrFields.setCode).isEqualTo("M1L")
        assertThat(result.stageTimingsMs).containsKey("footer_roi")
    }

    @Test
    fun `rodape confirmado com sigla conhecida nao e relido`() = runTest {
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
        assertThat(result.stageTimingsMs).doesNotContainKey("footer_roi")
    }

    @Test
    fun `sigla com marca de regulamentacao grudada conta como conhecida`() = runTest {
        var calls = 0
        val refiner = object : FooterRefiner {
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading? {
                calls++
                return null
            }
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "HSV6", cardNumber = "104", cardTotal = "101", footerMatched = true, charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("SV6-104", "Pikachu", "104", "SV6", null, null, 101)),
            visualScores = mapOf("SV6-104" to 0.9f),
            printedCodeMap = mapOf("SV6" to "SV6"),
            footerRefiner = refiner,
            resolveFor = { "SV6" },
        )

        engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun `ROI do rodape sem confirmacao nao apaga o rodape lido na carta inteira`() = runTest {
        val refiner = object : FooterRefiner {
            override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading =
                FooterReading(OcrFields(cardNumber = "7", cardTotal = "063"), variant = "original")
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "XYZ", cardNumber = "041", cardTotal = "086", footerMatched = true, charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, 86)),
            visualScores = mapOf("me04-041" to 0.9f),
            footerRefiner = refiner,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(result.ocrFields.setCode).isEqualTo("XYZ")
        assertThat(result.ocrFields.cardNumber).isEqualTo("041")
        assertThat(result.footerRoiVariant).isNull()
    }

    @Test
    fun `sem nome na carta inteira le a faixa do nome`() = runTest {
        var calls = 0
        val reader = object : NameRegionReader {
            override suspend fun read(image: CroppedCardImage, language: String): OcrFields {
                calls++
                return OcrFields(cardName = "Gourgeist ex", hp = "300")
            }
        }
        val engine = buildEngine(
            ocrFields = OcrFields(setCode = "CRI", cardNumber = "041", cardTotal = "086", footerMatched = true, hp = "310", charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("me04-041", "Gourgeist ex", "041", "me04", null, null, 86)),
            visualScores = mapOf("me04-041" to 0.9f),
            printedCodeMap = mapOf("CRI" to "me04"),
            nameRegionReader = reader,
        )

        val result = engine.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))

        assertThat(calls).isEqualTo(1)
        assertThat(result.nameFromRoi).isTrue()
        assertThat(result.ocrFields.cardName).isEqualTo("Gourgeist ex")
        // PS/HP já lido na carta inteira não é trocado.
        assertThat(result.ocrFields.hp).isEqualTo("310")
        assertThat(result.stageTimingsMs).containsKey("name_roi")
    }

    @Test
    fun `nome ja lido nao rele a faixa do nome e falha da ROI nao derruba`() = runTest {
        var calls = 0
        val reader = object : NameRegionReader {
            override suspend fun read(image: CroppedCardImage, language: String): OcrFields? {
                calls++
                error("não deveria ler")
            }
        }
        val withName = buildEngine(
            ocrFields = OcrFields(setCode = "sv01", cardNumber = "125", cardName = "Pikachu", charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null)),
            visualScores = mapOf("sv01-125" to 0.98f),
            nameRegionReader = reader,
        )
        assertThat(withName.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1")).nameFromRoi).isFalse()
        assertThat(calls).isEqualTo(0)

        val withoutName = buildEngine(
            ocrFields = OcrFields(setCode = "sv01", cardNumber = "125", charCount = 80),
            catalogCandidates = listOf(CatalogCardCandidate("sv01-125", "Pikachu", "125", "sv01", null, null)),
            visualScores = mapOf("sv01-125" to 0.98f),
            nameRegionReader = reader,
        )
        val result = withoutName.recognize(RecognitionInput(uri = "file:///tmp/a.jpg", batchId = "b1"))
        assertThat(calls).isEqualTo(1)
        assertThat(result.bestTcgdexId).isEqualTo("sv01-125")
        assertThat(result.nameFromRoi).isFalse()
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
        nameRegionReader: NameRegionReader = NoOpNameRegionReader,
        resolveFor: ((OcrFields) -> String?)? = null,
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

                override suspend fun resolveSetIdFor(fields: OcrFields, language: String): String? =
                    resolveFor?.invoke(fields) ?: resolveSetId(fields.setCode)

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
            nameRegionReader = nameRegionReader,
        )
    }

    class RecordingFallbackProvider {
        var calls: Int = 0
    }
}
