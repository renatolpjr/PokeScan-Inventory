package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.common.runCatchingCancellable
import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.RecognitionIssue
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.recognition.model.Candidate
import br.com.pokescan.inventory.domain.recognition.model.CandidateSource
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import br.com.pokescan.inventory.domain.recognition.model.RecognitionResult
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

class DefaultCardRecognitionEngine @Inject constructor(
    private val preprocessor: CardPreprocessor,
    private val ocrExtractor: OcrExtractor,
    private val catalog: CandidateCatalog,
    private val visualEmbedder: VisualEmbedder,
    private val candidateImageProvider: CandidateImageProvider,
    private val fallbackProvider: VisionFallbackProvider,
    private val privacyPolicy: RecognitionPrivacyPolicy,
    private val clockProvider: ClockProvider,
    private val embeddingCache: CandidateEmbeddingCache = NoOpCandidateEmbeddingCache,
    private val footerRefiner: FooterRefiner = NoOpFooterRefiner,
    private val nameRegionReader: NameRegionReader = NoOpNameRegionReader,
) : CardRecognitionEngine {

    override suspend fun recognize(input: RecognitionInput): RecognitionResult {
        val timings = linkedMapOf<String, Long>()

        val preStart = clockProvider.now()
        val preprocessed = preprocessor.preprocess(input)
        timings["preprocess"] = clockProvider.now() - preStart
        if (preprocessed == null) {
            return RecognitionResult(
                confidenceScore = 0,
                bestTcgdexId = null,
                topCandidates = emptyList(),
                ocrFields = OcrFields(),
                reviewStatus = ReviewStatus.UNIDENTIFIED,
                stageTimingsMs = timings,
                diagnosis = RecognitionDiagnosis(RecognitionIssue.RECORTE_FALHOU, DETAIL_PHOTO_UNREADABLE),
            )
        }

        val ocrStart = clockProvider.now()
        var cropped: CroppedCardImage = preprocessed
        var fields = ocrExtractor.extract(preprocessed, input.language)
        var usedAlternative = false
        // Contorno errado (ex.: a moldura da ilustração, com o reflexo do holo apagando a borda):
        // o OCR sai vazio. Tenta o recorte alternativo e fica com a leitura mais útil.
        val alternative = preprocessed.alternative
        if (fields.isWeak && alternative != null) {
            val altFields = ocrExtractor.extract(alternative, input.language)
            if (altFields.strength > fields.strength) {
                fields = altFields
                cropped = alternative
                usedAlternative = true
            }
        }
        timings["ocr"] = clockProvider.now() - ocrStart

        // OCR por ROI do rodapé: relê a região da numeração na foto original, em resolução máxima,
        // ampliada e com nitidez (depois variantes de contraste), quando o rodapé não foi
        // confirmado OU foi "confirmado" com uma sigla que não existe no catálogo (avaliação no
        // emulador: M1L lido "OMI"). Rodapé confirmado com sigla conhecida não é relido: reler
        // sempre trocou leituras certas por erradas (total 101 → 100) e dobrou o tempo por carta.
        var footerRoiVariant: String? = null
        val footerTrusted = fields.footerMatched && runCatchingCancellable { isKnownSetCode(fields, input) }.getOrDefault(false)
        if (!footerTrusted) {
            val roiStart = clockProvider.now()
            val reading = runCatchingCancellable { footerRefiner.refine(cropped, fields, input.language) }.getOrNull()
            if (reading != null) {
                val merged = fields.mergeFooter(reading.fields)
                if (merged != fields) {
                    fields = merged
                    footerRoiVariant = reading.variant
                }
                // Releitura que não confirmou o rodapé: guarda o texto lido só para o diagnóstico.
                if (!fields.footerMatched && reading.fields.footerText != null) {
                    fields = fields.copy(roiFooterText = reading.fields.footerText)
                }
            }
            timings["footer_roi"] = clockProvider.now() - roiStart
        }

        // OCR por ROI do nome: sem nome na carta inteira (texto sobre a arte, letras pequenas),
        // relê a faixa fixa do topo da carta endireitada, ampliada e com nitidez.
        var nameFromRoi = false
        if (fields.cardName == null) {
            val nameStart = clockProvider.now()
            val read = runCatchingCancellable { nameRegionReader.read(cropped, input.language) }.getOrNull()
            if (read?.cardName != null) {
                fields = fields.copy(cardName = read.cardName, hp = fields.hp ?: read.hp)
                nameFromRoi = true
            }
            timings["name_roi"] = clockProvider.now() - nameStart
        }

        // Idioma que a própria carta indica: o impresso no rodapé ("CRI EN 041/086") ou, sem ele,
        // a escrita detectada (kana → japonês; só ideogramas → chinês tradicional).
        val scriptLanguage = when (fields.detectedScript) {
            "ja" -> "ja"
            "zh" -> "zh-tw"
            else -> null
        }
        val cardLanguage = (fields.languageCode ?: scriptLanguage)?.takeIf { it in input.availableLanguages }
        var language = cardLanguage ?: input.language
        val cardLanguageSynced = cardLanguage == null ||
            runCatchingCancellable { catalog.hasCatalog(cardLanguage) }.getOrDefault(true)
        val resolvedSetId = runCatchingCancellable { catalog.resolveSetIdFor(fields, language) }.getOrNull()
        // Japonês: a sigla impressa é o próprio id da coleção. Casada só por semelhança ("SV20" →
        // SV2D) serve para achar candidatas, mas não confirma a carta.
        val trustedSetId = if (language == JAPANESE && resolvedSetId != null && fields.setCode != null &&
            !fields.setCode.equals(resolvedSetId, ignoreCase = true)
        ) {
            null
        } else {
            resolvedSetId
        }

        val candidatesStart = clockProvider.now()
        var rawCandidates = if (cardLanguageSynced) catalog.findCandidates(fields, language) else emptyList()
        // Sigla lida mas a coleção não está no catálogo escolhido (idioma do rodapé ilegível, ou
        // catálogo ainda sincronizando): tenta os outros catálogos baixados. Não vale para carta de
        // escrita CJK sem catálogo: casar só pelo número em outro idioma gera falso positivo
        // (ex.: Pikachu chinês 036/103 → Pincurchin DLR 036/103 em português).
        if (rawCandidates.isEmpty() && cardLanguageSynced && !isChinese(language) && (fields.setCode != null || fields.footerMatched)) {
            for (other in input.availableLanguages - language) {
                // Sigla reconhecida: em outro idioma só vale a mesma coleção (senão o número+total
                // de uma carta chinesa "30th C 036/103" casaria com outra coleção de 103 cartas).
                val found = catalog.findCandidates(fields, other)
                    .filter { resolvedSetId == null || it.setId.equals(resolvedSetId, ignoreCase = true) }
                if (found.isNotEmpty()) {
                    rawCandidates = found
                    language = other
                    break
                }
            }
        }
        // Total impresso lido e diferente do da coleção da candidata: é outra carta com o mesmo
        // número. Só se mantém quando a sigla confirma a coleção (OCR pode errar um dígito do total).
        rawCandidates = rawCandidates.filterNot { totalConflicts(it, fields, trustedSetId) }
        timings["candidate_lookup"] = clockProvider.now() - candidatesStart

        if (rawCandidates.isEmpty()) {
            return RecognitionResult(
                confidenceScore = 0,
                bestTcgdexId = null,
                topCandidates = emptyList(),
                ocrFields = fields,
                reviewStatus = ReviewStatus.UNIDENTIFIED,
                stageTimingsMs = timings,
                language = language,
                diagnosis = diagnoseUnidentified(fields, preprocessed, cardLanguage, cardLanguageSynced, resolvedSetId),
                preprocessPath = cropped.preprocessPath,
                cropAreaRatio = cropped.areaRatio,
                usedAlternativeCrop = usedAlternative,
                footerRoiVariant = footerRoiVariant,
                nameFromRoi = nameFromRoi,
            )
        }

        val rankingStart = clockProvider.now()
        val ranked = rankCandidates(
            candidates = rawCandidates,
            fields = fields,
            resolvedSetId = trustedSetId,
            croppedBytes = cropped.bytes,
            language = language,
        )
        timings["visual_tiebreak"] = clockProvider.now() - rankingStart

        var finalRanked = ranked
        var best = ranked.firstOrNull()
        var confidence = ((best?.score ?: 0.0) * 100).roundToInt().coerceIn(0, 100)
        // Sem sigla nem nome confirmando, só o número não basta para aprovar sozinho, qualquer que
        // seja o limite configurado (ex.: plano B da PokéWallet sem sigla vai sempre para revisão).
        var evidenceConfirmed = true
        best?.let { top ->
            val candidate = rawCandidates.first { it.tcgdexId == top.tcgdexId }
            val cap = maxConfidenceForEvidence(candidate, fields, trustedSetId)
            evidenceConfirmed = cap >= 100
            confidence = confidence.coerceAtMost(cap)
            // A carta de número "vizinho" (117 × 017 lido) parece bem mais com a foto: o número lido
            // pode estar errado; não aprova sozinho.
            val topVisual = top.visualScore
            if (topVisual != null && ranked.any { other ->
                    other.tcgdexId != top.tcgdexId && (other.visualScore ?: 0.0) > topVisual + VISUAL_DOUBT_MARGIN &&
                        rawCandidates.firstOrNull { it.tcgdexId == other.tcgdexId }
                            ?.let { OcrDigitConfusion.similarNumber(fields.cardNumber, it.localId) } == true
                }
            ) {
                evidenceConfirmed = false
            }
        }
        val threshold = input.autoApproveThreshold.coerceIn(MIN_THRESHOLD, 100)
        fun approved() = confidence >= threshold && evidenceConfirmed

        if (!approved() && privacyPolicy.canSendLowConfidenceImages() && fallbackProvider.isConfigured()) {
            val fallbackStart = clockProvider.now()
            val fallback = fallbackProvider.refine(
                croppedCardImage = cropped.bytes,
                hint = fields,
                currentCandidates = rawCandidates,
            )
            timings["fallback"] = clockProvider.now() - fallbackStart

            if (fallback != null && fallback.confidenceScore > confidence) {
                val normalized = (fallback.confidenceScore / 100.0).coerceIn(0.0, 1.0)
                val fallbackCandidate = Candidate(
                    tcgdexId = fallback.tcgdexId,
                    score = normalized,
                    ocrScore = max(best?.ocrScore ?: 0.0, normalized * 0.7),
                    visualScore = normalized,
                    source = CandidateSource.FALLBACK,
                )
                finalRanked = listOf(fallbackCandidate) + ranked.filterNot { it.tcgdexId == fallback.tcgdexId }
                best = finalRanked.first()
                confidence = fallback.confidenceScore.coerceIn(0, 100)
                // A visão generativa olhou a carta inteira: a decisão dela vale como confirmação.
                evidenceConfirmed = true
            }
        }

        val status = when {
            best == null -> ReviewStatus.UNIDENTIFIED
            approved() -> ReviewStatus.AUTO_APPROVED
            else -> ReviewStatus.NEEDS_REVIEW
        }

        return RecognitionResult(
            confidenceScore = confidence,
            bestTcgdexId = best?.tcgdexId,
            // Todas as candidatas (até 12) vão para a revisão rápida, que mostra em carrossel.
            topCandidates = finalRanked.take(MAX_REVIEW_CANDIDATES),
            ocrFields = fields,
            reviewStatus = status,
            stageTimingsMs = timings,
            language = language,
            diagnosis = when (status) {
                ReviewStatus.NEEDS_REVIEW -> RecognitionDiagnosis(RecognitionIssue.BAIXA_CONFIANCA, readDetail(fields))
                ReviewStatus.UNIDENTIFIED ->
                    diagnoseUnidentified(fields, preprocessed, cardLanguage, cardLanguageSynced, resolvedSetId)
                else -> null
            },
            preprocessPath = cropped.preprocessPath,
            cropAreaRatio = cropped.areaRatio,
            usedAlternativeCrop = usedAlternative,
            footerRoiVariant = footerRoiVariant,
            nameFromRoi = nameFromRoi,
        )
    }

    /** Por que nada foi encontrado, do mais acionável para o mais genérico. */
    private fun diagnoseUnidentified(
        fields: OcrFields,
        primaryCrop: CroppedCardImage,
        cardLanguage: String?,
        cardLanguageSynced: Boolean,
        resolvedSetId: String?,
    ): RecognitionDiagnosis = when {
        cardLanguage != null && !cardLanguageSynced ->
            RecognitionDiagnosis(RecognitionIssue.CATALOGO_IDIOMA_AUSENTE, cardLanguage)
        fields.ocrError != null -> RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL, readDetail(fields))
        // As bordas não foram achadas (o recorte principal já foi o central).
        fields.isWeak && primaryCrop.preprocessPath == PreprocessPath.CENTER_CROP_FALLBACK ->
            RecognitionDiagnosis(RecognitionIssue.RECORTE_FALHOU, readDetail(fields))
        fields.isWeak -> RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL, readDetail(fields))
        fields.setCode != null && resolvedSetId == null ->
            RecognitionDiagnosis(RecognitionIssue.COLECAO_NAO_SINCRONIZADA, fields.setCode)
        else -> RecognitionDiagnosis(RecognitionIssue.SEM_CANDIDATAS, readSummary(fields))
    }

    /**
     * O que o reconhecimento leu, em português, para a tela de detalhe (sigla/coleção, numeração, nome,
     * texto bruto do rodapé e da releitura em alta resolução). Null quando nada foi lido; o OCR com erro
     * mostra o erro.
     */
    private fun readDetail(fields: OcrFields): String? {
        val parts = listOfNotNull(
            fields.setCode?.let { "coleção $it" },
            listOfNotNull(fields.cardNumber, fields.cardTotal).joinToString("/").ifBlank { null }?.let { "número $it" },
            fields.cardName?.let { "nome \"$it\"" },
            fields.footerText?.let { "rodapé \"${it.clean()}\"" },
            fields.roiFooterText?.takeIf { it != fields.footerText }?.let { "releitura do rodapé \"${it.clean()}\"" },
            fields.ocrError?.let { "erro do OCR: ${it.clean()}" },
        )
        return parts.joinToString(" · ").ifBlank { "nada legível" }
    }

    private fun String.clean(): String = replace(Regex("\\s+"), " ").replace('"', '\'').trim().take(MAX_READ_TEXT)

    /** O que foi lido, para mostrar ao usuário (ex.: "CRI 041/086", "246/208"). */
    private fun readSummary(fields: OcrFields): String? {
        val number = listOfNotNull(fields.cardNumber, fields.cardTotal).joinToString("/").ifBlank { null }
        return listOfNotNull(fields.setCode, number, fields.cardName).joinToString(" ").ifBlank { null }
    }

    private fun setConfirmed(candidate: CatalogCardCandidate, fields: OcrFields, resolvedSetId: String?): Boolean =
        (resolvedSetId != null && resolvedSetId.equals(candidate.setId, ignoreCase = true)) ||
            (fields.setCode != null && fields.setCode.equals(candidate.setId, ignoreCase = true))

    private fun nameMatches(candidate: CatalogCardCandidate, fields: OcrFields): Boolean =
        CardNameMatch.matches(candidate.name, fields.cardName)

    /** Número lido diferente do da carta (mesmo que só por um dígito parecido: 17 × 117). */
    private fun numberDiffers(candidate: CatalogCardCandidate, fields: OcrFields): Boolean {
        val read = fields.cardNumber?.takeIf { it.isNotBlank() } ?: return false
        return stripZeros(normalizeCardNumber(read)) != stripZeros(normalizeCardNumber(candidate.localId))
    }

    private fun printedTotalRead(fields: OcrFields): Int? = fields.cardTotal?.trimStart('0')?.toIntOrNull()

    /**
     * O total lido descarta a candidata só quando não pode ser ela com um dígito lido errado:
     * "070" não descarta a coleção de 71 cartas (o OCR troca 1 por 0), "086" descarta a de 103.
     */
    private fun totalConflicts(candidate: CatalogCardCandidate, fields: OcrFields, resolvedSetId: String?): Boolean {
        val total = printedTotalRead(fields) ?: return false
        val printed = candidate.printedTotal ?: return false
        return !OcrDigitConfusion.compatible(total, printed) && !setConfirmed(candidate, fields, resolvedSetId)
    }

    /** Total lido diferente do impresso da candidata, mas explicável por um dígito trocado. */
    private fun totalOnlySimilar(candidate: CatalogCardCandidate, fields: OcrFields): Boolean {
        val total = printedTotalRead(fields) ?: return false
        val printed = candidate.printedTotal ?: return false
        return total != printed && OcrDigitConfusion.compatible(total, printed)
    }

    /**
     * Teto de confiança pelo que confirma a carta: sigla ou nome = sem teto; número + total
     * impresso = revisão; só o número (total ilegível) = revisão com confiança baixa.
     */
    private fun maxConfidenceForEvidence(
        candidate: CatalogCardCandidate,
        fields: OcrFields,
        resolvedSetId: String?,
    ): Int {
        val setOk = setConfirmed(candidate, fields, resolvedSetId)
        val nameOk = nameMatches(candidate, fields)
        if (setOk || nameOk) {
            if (!numberDiffers(candidate, fields)) return 100
            // Sigla confirma mas o número lido é outro (dígito trocado pelo OCR): revisão. Só o nome igual
            // com número diferente é a mesma criatura de outra coleção (caso real: Medicham M2a 207/193
            // aprovada como SV10 054): revisão com confiança menor.
            return if (setOk) NUMBER_AND_TOTAL_CAP else NAME_WITH_OTHER_NUMBER_CAP
        }
        // Total com um dígito trocado (070 × 71) não confirma: fica como "só o número".
        val totalMatches = printedTotalRead(fields)?.let { it == candidate.printedTotal } == true
        return if (totalMatches) NUMBER_AND_TOTAL_CAP else NUMBER_ONLY_CAP
    }

    private suspend fun rankCandidates(
        candidates: List<CatalogCardCandidate>,
        fields: br.com.pokescan.inventory.domain.recognition.model.OcrFields,
        resolvedSetId: String?,
        croppedBytes: ByteArray,
        language: String,
    ): List<Candidate> {
        val queryEmbedding = runCatchingCancellable { visualEmbedder.embed(croppedBytes) }.getOrNull()

        return candidates.map { candidate ->
            val ocrScore = if (footerConfirms(candidate, fields, resolvedSetId)) {
                1.0 // sigla + número (+ total) impressos batem com o catálogo: identificação direta
            } else {
                computeOcrScore(candidate, fields, resolvedSetId)
            }
            val visualScore = computeVisualScore(
                queryEmbedding = queryEmbedding,
                tcgdexId = candidate.tcgdexId,
                language = language,
            )
            val blended = if (visualScore != null) {
                (ocrScore * 0.60) + (visualScore * 0.40)
            } else {
                ocrScore
            }
            // Empate entre a coleção do total lido e a "vizinha" (070 × 071): a do total exato na frente.
            var finalScore = blended
            if (totalOnlySimilar(candidate, fields)) finalScore -= SIMILAR_TOTAL_PENALTY
            if (OcrDigitConfusion.similarNumber(fields.cardNumber, candidate.localId)) finalScore -= SIMILAR_TOTAL_PENALTY
            Candidate(
                tcgdexId = candidate.tcgdexId,
                score = finalScore.coerceIn(0.0, 1.0),
                ocrScore = ocrScore,
                visualScore = visualScore,
                source = if (visualScore == null) CandidateSource.OCR else CandidateSource.VISUAL,
            )
        }.sortedByDescending { it.score }
    }

    private suspend fun computeVisualScore(
        queryEmbedding: FloatArray?,
        tcgdexId: String,
        language: String,
    ): Double? {
        queryEmbedding ?: return null
        val candidateEmbedding = candidateEmbedding(tcgdexId, language, expectedSize = queryEmbedding.size)
            ?: return null
        val similarity = cosineSimilarity(queryEmbedding, candidateEmbedding)
        return ((similarity + 1.0) / 2.0).coerceIn(0.0, 1.0)
    }

    /**
     * Usa o embedding em cache quando ele tem a mesma dimensão do embedding da consulta
     * (dimensões diferentes indicam outro modelo, ex.: stub vs. MediaPipe).
     */
    private suspend fun candidateEmbedding(tcgdexId: String, language: String, expectedSize: Int): FloatArray? {
        runCatchingCancellable { embeddingCache.get(tcgdexId, language) }.getOrNull()
            ?.takeIf { it.size == expectedSize }
            ?.let { return it }
        val bytes = runCatchingCancellable { candidateImageProvider.getLowResImageBytes(tcgdexId, language) }
            .getOrNull() ?: return null
        val embedding = runCatchingCancellable { visualEmbedder.embed(bytes) }.getOrNull() ?: return null
        runCatchingCancellable { embeddingCache.put(tcgdexId, language, embedding) }
        return embedding
    }

    private fun computeOcrScore(
        candidate: CatalogCardCandidate,
        fields: br.com.pokescan.inventory.domain.recognition.model.OcrFields,
        resolvedSetId: String?,
    ): Double {
        val numberScore = when {
            fields.cardNumber.isNullOrBlank() -> 0.4
            stripZeros(normalizeCardNumber(fields.cardNumber)) == stripZeros(normalizeCardNumber(candidate.localId)) -> 1.0
            // Um dígito parecido trocado (o "1" de 117 lido como letra/zero): crédito parcial.
            OcrDigitConfusion.similarNumber(fields.cardNumber, candidate.localId) -> SIMILAR_NUMBER_SCORE
            else -> 0.0
        }
        val setScore = when {
            fields.setCode.isNullOrBlank() -> 0.4
            // O OCR lê o código impresso (SVI); o catálogo usa o set.id (sv01).
            resolvedSetId != null && resolvedSetId.equals(candidate.setId, ignoreCase = true) -> 1.0
            fields.setCode.equals(candidate.setId, ignoreCase = true) -> 1.0
            else -> 0.0
        }
        val nameScore = when {
            fields.cardName.isNullOrBlank() -> 0.35
            normalizeText(fields.cardName) == normalizeText(candidate.name) -> 1.0
            normalizeText(candidate.name).contains(normalizeText(fields.cardName)) -> 0.75
            else -> 0.0
        }
        return ((numberScore * 0.45) + (setScore * 0.30) + (nameScore * 0.25)).coerceIn(0.0, 1.0)
    }

    /** Rodapé lido inteiro e coerente com a carta: mesma coleção, número e (se lido) total impresso. */
    private fun footerConfirms(candidate: CatalogCardCandidate, fields: OcrFields, resolvedSetId: String?): Boolean {
        if (!fields.footerMatched || resolvedSetId == null || !resolvedSetId.equals(candidate.setId, ignoreCase = true)) {
            return false
        }
        val number = fields.cardNumber ?: return false
        if (stripZeros(normalizeCardNumber(number)) != stripZeros(normalizeCardNumber(candidate.localId))) return false
        val total = fields.cardTotal?.toIntOrNull()
        // Sigla e número batem: um dígito do total lido errado (071 → 070) não desfaz a identificação.
        return total == null || candidate.printedTotal == null || OcrDigitConfusion.compatible(total, candidate.printedTotal)
    }

    /**
     * Carta chinesa: não procura em outros idiomas. O número+total dela casa por acaso com coleções
     * de outros idiomas (Pikachu 036/103 → Pincurchin DLR 036/103 em português).
     */
    /**
     * A sigla lida é de uma coleção do catálogo: sigla impressa exata, ou o id da coleção (japonês)
     * igual à sigla, aceitando a marca de regulamentação grudada na frente ("HSV6" → SV6). Sigla
     * casada só por semelhança ("OMI" → SV9a pelo total) não conta.
     */
    private suspend fun isKnownSetCode(fields: OcrFields, input: RecognitionInput): Boolean {
        val code = fields.setCode?.let(::compactCode)?.takeIf { it.isNotEmpty() } ?: return false
        if (catalog.resolveSetId(fields.setCode) != null) return true
        val resolved = catalog.resolveSetIdFor(fields, provisionalLanguage(fields, input))?.let(::compactCode) ?: return false
        return code == resolved || (code.endsWith(resolved) && code.length - resolved.length <= 1)
    }

    private fun compactCode(code: String): String = code.uppercase().filter { it.isLetterOrDigit() }

    /** Idioma provável antes da releitura do rodapé (mesma regra usada depois para o catálogo). */
    private fun provisionalLanguage(fields: OcrFields, input: RecognitionInput): String {
        val script = when (fields.detectedScript) {
            "ja" -> "ja"
            "zh" -> "zh-tw"
            else -> null
        }
        return (fields.languageCode ?: script)?.takeIf { it in input.availableLanguages } ?: input.language
    }

    private fun isChinese(language: String): Boolean = language.startsWith("zh")

    private fun stripZeros(value: String): String = value.trimStart('0').ifEmpty { "0" }

    private fun normalizeCardNumber(value: String?): String =
        value.orEmpty().uppercase().replace(" ", "").replace("-", "")

    private fun normalizeText(value: String?): String = CardNameMatch.normalize(value)

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return -1.0
        var dot = 0.0
        var aNorm = 0.0
        var bNorm = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            aNorm += av * av
            bNorm += bv * bv
        }
        if (aNorm == 0.0 || bNorm == 0.0) return -1.0
        return dot / (kotlin.math.sqrt(aNorm) * kotlin.math.sqrt(bNorm))
    }

    private companion object {
        const val MAX_REVIEW_CANDIDATES = 12
        /** Limite mínimo aceito para a aprovação automática (Ajustes vai de 40 a 100). */
        const val MIN_THRESHOLD = 40

        /** Número + total impresso batem, sem sigla/nome: vai para revisão. */
        const val NUMBER_AND_TOTAL_CAP = 80
        private const val MAX_READ_TEXT = 120

        /** Só o número bate (total ilegível): revisão com confiança baixa. */
        const val NUMBER_ONLY_CAP = 60

        /** Nome bate mas o número lido é de outra carta: revisão. */
        const val NAME_WITH_OTHER_NUMBER_CAP = 60

        const val DETAIL_PHOTO_UNREADABLE = "foto"

        const val JAPANESE = "ja"

        /** Desconto da candidata cujo total só bate com um dígito trocado. */
        const val SIMILAR_TOTAL_PENALTY = 0.01

        /**
         * Nota do número quando só difere do lido por um dígito parecido (17 × 117): conta como o
         * número; o desconto no ranking põe o exato na frente no empate e o nome/imagem decidem.
         */
        const val SIMILAR_NUMBER_SCORE = 1.0

        /** Quanto a carta de número "vizinho" precisa parecer mais com a foto para pôr a leitura em dúvida. */
        const val VISUAL_DOUBT_MARGIN = 0.05
    }
}
