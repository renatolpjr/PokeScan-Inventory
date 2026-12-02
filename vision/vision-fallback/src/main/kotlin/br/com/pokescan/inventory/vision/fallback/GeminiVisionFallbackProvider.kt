package br.com.pokescan.inventory.vision.fallback

import android.util.Log
import br.com.pokescan.inventory.domain.recognition.RecognitionPrivacyPolicy
import br.com.pokescan.inventory.domain.recognition.VisionFallbackProvider
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.Locale
import javax.inject.Inject

private const val TAG = "GeminiFallback"
private const val GEMINI_MODEL = "gemini-2.5-flash"
private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"
private const val API_KEY_HEADER = "x-goog-api-key"
private const val JSON_MEDIA = "application/json; charset=utf-8"

data class GeminiHttpResponse(
    val code: Int,
    val body: String,
)

interface GeminiHttpTransport {
    @Throws(IOException::class)
    fun generateContent(apiKey: String, payload: String): GeminiHttpResponse
}

class OkHttpGeminiTransport @Inject constructor(
    okHttpClient: OkHttpClient,
) : GeminiHttpTransport {

    private val client = okHttpClient.newBuilder()
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    override fun generateContent(apiKey: String, payload: String): GeminiHttpResponse {
        val request = Request.Builder()
            .url(GEMINI_URL)
            .header(API_KEY_HEADER, apiKey)
            .post(payload.toRequestBody(JSON_MEDIA.toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            return GeminiHttpResponse(
                code = response.code,
                body = response.body?.string().orEmpty(),
            )
        }
    }
}

class GeminiVisionFallbackProvider @Inject constructor(
    private val transport: GeminiHttpTransport,
    private val sanitizer: PrivacySanitizer,
    private val privacyPolicy: RecognitionPrivacyPolicy,
    private val apiKeyProvider: GeminiApiKeyProvider,
) : VisionFallbackProvider {

    override val id: String = "gemini_flash"

    override suspend fun isConfigured(): Boolean = apiKey().isNotBlank()

    override suspend fun refine(
        croppedCardImage: ByteArray,
        hint: OcrFields,
        currentCandidates: List<CatalogCardCandidate>,
    ): FallbackSuggestion? {
        if (currentCandidates.isEmpty()) return null
        if (!privacyPolicy.canSendLowConfidenceImages()) return null

        val apiKey = apiKey()
        if (apiKey.isBlank()) {
            Log.i(TAG, "Gemini não configurado (sem API key no SecretStore).")
            return null
        }

        val sanitized = withContext(Dispatchers.Default) { sanitizer.minimizePayload(croppedCardImage) }
        val prompt = buildPrompt(hint)
        val payload = buildPayload(prompt = prompt, imageBytes = sanitized)

        val response = withContext(Dispatchers.IO) { requestWithRetry(apiKey = apiKey, payload = payload) } ?: return null
        if (response.code !in 200..299) {
            Log.w(TAG, "Gemini retornou HTTP ${response.code}.")
            return null
        }

        val rawText = extractTextCandidate(response.body) ?: return null
        val guess = parseStrictJsonGuess(rawText) ?: return null
        val bestMatch = selectBestCandidate(guess, currentCandidates) ?: return null

        val confidence = guess.confidence?.coerceIn(0, 100)
            ?: estimateConfidence(guess, bestMatch)

        return FallbackSuggestion(
            tcgdexId = bestMatch.tcgdexId,
            confidenceScore = confidence,
            rationale = guess.rationale ?: "Gemini: sugestão por visão + OCR",
        )
    }

    private fun apiKey(): String = runCatching { apiKeyProvider.apiKey() }.getOrNull().orEmpty().trim()

    private fun requestWithRetry(apiKey: String, payload: String): GeminiHttpResponse? {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < MAX_ATTEMPTS) {
            attempt += 1
            try {
                val response = transport.generateContent(apiKey, payload)
                val shouldRetry = response.code == 429 || response.code >= 500
                if (!shouldRetry || attempt >= MAX_ATTEMPTS) {
                    return response
                }
            } catch (timeout: SocketTimeoutException) {
                lastError = timeout
                if (attempt >= MAX_ATTEMPTS) {
                    Log.w(TAG, "Timeout ao chamar Gemini (tentativas esgotadas).")
                    return null
                }
            } catch (io: IOException) {
                lastError = io
                if (attempt >= MAX_ATTEMPTS) {
                    Log.w(TAG, "Falha de rede ao chamar Gemini: ${io.javaClass.simpleName}")
                    return null
                }
            }
        }
        if (lastError != null) {
            Log.w(TAG, "Gemini indisponível após retentativas.")
        }
        return null
    }

    private fun buildPrompt(hint: OcrFields): String {
        val safeName = hint.cardName.orEmpty().ifBlank { "desconhecido" }
        val safeNumber = hint.cardNumber.orEmpty().ifBlank { "desconhecido" }
        val safeSet = hint.setCode.orEmpty().ifBlank { "desconhecido" }

        return """
            Você é um identificador de carta Pokémon TCG.
            Responda SOMENTE JSON válido em uma única linha, sem markdown.
            Campos obrigatórios: nome, colecao, numero, raridade, confidence, rationale.
            confidence deve ser inteiro de 0 a 100.
            Use como pista OCR: nome=$safeName; numero=$safeNumber; colecao=$safeSet.
        """.trimIndent()
    }

    private fun buildPayload(prompt: String, imageBytes: ByteArray): String {
        val imageBase64 = Base64.getEncoder().encodeToString(imageBytes)
        val payload = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject { put("text", prompt) }
                        addJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", "image/jpeg")
                                put("data", imageBase64)
                            }
                        }
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("temperature", 0.1)
            }
        }
        return payload.toString()
    }

    private fun extractTextCandidate(body: String): String? {
        return runCatching {
            val root = Json.parseToJsonElement(body).jsonObject
            root["candidates"]
                ?.jsonArray
                ?.firstOrNull()
                ?.jsonObject
                ?.get("content")
                ?.jsonObject
                ?.get("parts")
                ?.jsonArray
                ?.firstOrNull { part ->
                    part.jsonObject["text"] != null
                }
                ?.jsonObject
                ?.get("text")
                ?.jsonPrimitive
                ?.content
        }.getOrNull()?.trim()?.trim('`')
    }

    private fun parseStrictJsonGuess(text: String): GeminiGuess? {
        val compact = text
            .removePrefix("json")
            .trim()
            .let { candidate ->
                val start = candidate.indexOf('{')
                val end = candidate.lastIndexOf('}')
                if (start >= 0 && end > start) candidate.substring(start, end + 1) else candidate
            }

        return runCatching {
            val obj = Json.parseToJsonElement(compact).jsonObject
            GeminiGuess(
                nome = obj["nome"]?.jsonPrimitive?.content?.trim().orEmpty(),
                colecao = obj["colecao"]?.jsonPrimitive?.content?.trim().orEmpty(),
                numero = obj["numero"]?.jsonPrimitive?.content?.trim().orEmpty(),
                raridade = obj["raridade"]?.jsonPrimitive?.content?.trim().orEmpty(),
                confidence = obj["confidence"]?.jsonPrimitive?.intOrNull,
                rationale = obj["rationale"]?.jsonPrimitive?.contentOrNull,
            )
        }.getOrNull()?.takeIf { it.nome.isNotBlank() || it.numero.isNotBlank() }
    }

    private fun selectBestCandidate(
        guess: GeminiGuess,
        candidates: List<CatalogCardCandidate>,
    ): CatalogCardCandidate? {
        val normalizedName = normalize(guess.nome)
        val normalizedNumber = normalizeNumber(guess.numero)
        val normalizedSet = normalize(guess.colecao)
        val normalizedRarity = normalize(guess.raridade)

        return candidates.maxByOrNull { candidate ->
            var score = 0
            val cName = normalize(candidate.name)
            val cNumber = normalizeNumber(candidate.localId)
            val cSet = normalize(candidate.setId)
            val cRarity = normalize(candidate.rarity.orEmpty())

            if (normalizedName.isNotBlank() && (cName == normalizedName || cName.contains(normalizedName))) score += 3
            if (normalizedNumber.isNotBlank() && cNumber == normalizedNumber) score += 2
            if (normalizedSet.isNotBlank() && (cSet == normalizedSet || cSet.contains(normalizedSet))) score += 2
            if (normalizedRarity.isNotBlank() && cRarity == normalizedRarity) score += 1
            score
        }?.takeIf { candidate ->
            val cName = normalize(candidate.name)
            val cNumber = normalizeNumber(candidate.localId)
            val cSet = normalize(candidate.setId)
            cName.isNotBlank() && (
                normalize(guess.nome).isNotBlank() && cName.contains(normalize(guess.nome)) ||
                    normalizeNumber(guess.numero).isNotBlank() && cNumber == normalizeNumber(guess.numero) ||
                    normalize(guess.colecao).isNotBlank() && cSet.contains(normalize(guess.colecao))
                )
        }
    }

    private fun estimateConfidence(guess: GeminiGuess, candidate: CatalogCardCandidate): Int {
        var confidence = 60
        if (normalize(guess.nome).isNotBlank() && normalize(candidate.name).contains(normalize(guess.nome))) confidence += 15
        if (normalizeNumber(guess.numero).isNotBlank() && normalizeNumber(candidate.localId) == normalizeNumber(guess.numero)) confidence += 15
        if (normalize(guess.colecao).isNotBlank() && normalize(candidate.setId).contains(normalize(guess.colecao))) confidence += 10
        return confidence.coerceIn(0, 100)
    }

    private fun normalize(value: String): String =
        value.uppercase(Locale.ROOT).replace("[^A-Z0-9]".toRegex(), "")

    private fun normalizeNumber(value: String): String =
        value.uppercase(Locale.ROOT).replace(" ", "").replace("-", "")

    private data class GeminiGuess(
        val nome: String,
        val colecao: String,
        val numero: String,
        val raridade: String,
        val confidence: Int?,
        val rationale: String?,
    )

    private companion object {
        const val MAX_ATTEMPTS = 2
    }
}
