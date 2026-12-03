package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.common.runCatchingCancellable
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.recognition.model.Candidate
import br.com.pokescan.inventory.domain.recognition.model.CandidateSource
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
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
) : CardRecognitionEngine {

    override suspend fun recognize(input: RecognitionInput): RecognitionResult {
        val timings = linkedMapOf<String, Long>()

        val preStart = clockProvider.now()
        val cropped = preprocessor.preprocess(input)
        timings["preprocess"] = clockProvider.now() - preStart
        if (cropped == null) {
            return RecognitionResult(
                confidenceScore = 0,
                bestTcgdexId = null,
                topCandidates = emptyList(),
                ocrFields = br.com.pokescan.inventory.domain.recognition.model.OcrFields(),
                reviewStatus = ReviewStatus.UNIDENTIFIED,
                stageTimingsMs = timings,
            )
        }

        val ocrStart = clockProvider.now()
        val fields = ocrExtractor.extract(cropped, input.language)
        timings["ocr"] = clockProvider.now() - ocrStart

        // Carta com idioma impresso no rodapé (ex.: "CRI EN 041/086") é procurada no catálogo
        // daquele idioma, se ele estiver no aparelho; senão, no idioma configurado.
        var language = fields.languageCode?.takeIf { it in input.availableLanguages } ?: input.language

        val candidatesStart = clockProvider.now()
        var rawCandidates = catalog.findCandidates(fields, language)
        // Sigla lida mas a coleção não está no catálogo escolhido (idioma do rodapé ilegível, ou
        // catálogo ainda sincronizando): tenta os outros catálogos baixados.
        if (rawCandidates.isEmpty() && (fields.setCode != null || fields.footerMatched)) {
            for (other in input.availableLanguages - language) {
                val found = catalog.findCandidates(fields, other)
                if (found.isNotEmpty()) {
                    rawCandidates = found
                    language = other
                    break
                }
            }
        }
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
            )
        }

        val rankingStart = clockProvider.now()
        val resolvedSetId = runCatchingCancellable { catalog.resolveSetId(fields.setCode) }.getOrNull()
        val ranked = rankCandidates(
            candidates = rawCandidates,
            fields = fields,
            resolvedSetId = resolvedSetId,
            croppedBytes = cropped.bytes,
            language = language,
        )
        timings["visual_tiebreak"] = clockProvider.now() - rankingStart

        var finalRanked = ranked
        var best = ranked.firstOrNull()
        var confidence = ((best?.score ?: 0.0) * 100).roundToInt().coerceIn(0, 100)

        if (confidence < FALLBACK_GATE && privacyPolicy.canSendLowConfidenceImages() && fallbackProvider.isConfigured()) {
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
            }
        }

        val status = when {
            best == null -> ReviewStatus.UNIDENTIFIED
            confidence >= FALLBACK_GATE -> ReviewStatus.AUTO_APPROVED
            else -> ReviewStatus.NEEDS_REVIEW
        }

        return RecognitionResult(
            confidenceScore = confidence,
            bestTcgdexId = best?.tcgdexId,
            topCandidates = finalRanked.take(3),
            ocrFields = fields,
            reviewStatus = status,
            stageTimingsMs = timings,
            language = language,
        )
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
            val finalScore = if (visualScore != null) {
                (ocrScore * 0.60) + (visualScore * 0.40)
            } else {
                ocrScore
            }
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
        return total == null || candidate.printedTotal == null || total == candidate.printedTotal
    }

    private fun stripZeros(value: String): String = value.trimStart('0').ifEmpty { "0" }

    private fun normalizeCardNumber(value: String?): String =
        value.orEmpty().uppercase().replace(" ", "").replace("-", "")

    private fun normalizeText(value: String?): String =
        value.orEmpty().uppercase().replace("[^A-Z0-9]".toRegex(), "")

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
        const val FALLBACK_GATE = 85
    }
}
