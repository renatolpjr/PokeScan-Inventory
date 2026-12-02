package br.com.pokescan.inventory.vision.fallback

import br.com.pokescan.inventory.domain.recognition.RecognitionPrivacyPolicy
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class GeminiVisionFallbackProviderTest {

    private val candidates = listOf(
        CatalogCardCandidate(
            tcgdexId = "sv01-125",
            name = "Pikachu",
            localId = "125",
            setId = "sv01",
            imageBaseUrl = null,
            rarity = "Rare",
        ),
    )

    @Test
    fun `retorna sugestao quando resposta e valida`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(
                GeminiHttpResponse(
                    code = 200,
                    body = """
                        {
                          "candidates": [{"content": {"parts": [{"text": "{\"nome\":\"Pikachu\",\"colecao\":\"sv01\",\"numero\":\"125\",\"raridade\":\"Rare\",\"confidence\":95,\"rationale\":\"match\"}"}]}}]
                        }
                    """.trimIndent(),
                ),
            ),
        )

        val provider = provider(transport = transport, consent = true, apiKey = "key-test")
        val suggestion = provider.refine(byteArrayOf(1, 2, 3), OcrFields(), candidates)

        assertThat(suggestion).isNotNull()
        assertThat(suggestion!!.tcgdexId).isEqualTo("sv01-125")
        assertThat(suggestion.confidenceScore).isEqualTo(95)
        assertThat(transport.calls).isEqualTo(1)
    }

    @Test
    fun `retorna nulo para json invalido`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(
                GeminiHttpResponse(code = 200, body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"nao-json\"}]}}]}"),
            ),
        )

        val provider = provider(transport = transport, consent = true, apiKey = "key-test")
        val suggestion = provider.refine(byteArrayOf(1), OcrFields(), candidates)

        assertThat(suggestion).isNull()
    }

    @Test
    fun `faz retry em 429 e funciona na segunda tentativa`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(
                GeminiHttpResponse(code = 429, body = "busy"),
                GeminiHttpResponse(
                    code = 200,
                    body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"nome\\\":\\\"Pikachu\\\",\\\"colecao\\\":\\\"sv01\\\",\\\"numero\\\":\\\"125\\\",\\\"raridade\\\":\\\"Rare\\\",\\\"confidence\\\":89,\\\"rationale\\\":\\\"ok\\\"}\"}]}}]}",
                ),
            ),
        )
        val provider = provider(transport = transport, consent = true, apiKey = "key-test")

        val suggestion = provider.refine(byteArrayOf(9), OcrFields(), candidates)

        assertThat(suggestion).isNotNull()
        assertThat(transport.calls).isEqualTo(2)
    }

    @Test
    fun `retorna nulo em timeout apos tentativas`() = runTest {
        val transport = object : GeminiHttpTransport {
            override fun generateContent(apiKey: String, payload: String): GeminiHttpResponse {
                throw SocketTimeoutException("timeout")
            }
        }

        val provider = provider(transport = transport, consent = true, apiKey = "key-test")
        val suggestion = provider.refine(byteArrayOf(7), OcrFields(), candidates)

        assertThat(suggestion).isNull()
    }

    @Test
    fun `retorna nulo em http 500 apos retry`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(
                GeminiHttpResponse(code = 500, body = "e1"),
                GeminiHttpResponse(code = 500, body = "e2"),
            ),
        )
        val provider = provider(transport = transport, consent = true, apiKey = "key-test")

        val suggestion = provider.refine(byteArrayOf(1), OcrFields(), candidates)

        assertThat(suggestion).isNull()
        assertThat(transport.calls).isEqualTo(2)
    }

    @Test
    fun `nao chama rede sem chave`() = runTest {
        val transport = FakeTransport(responses = mutableListOf())
        val provider = provider(transport = transport, consent = true, apiKey = "")

        val suggestion = provider.refine(byteArrayOf(1), OcrFields(), candidates)

        assertThat(suggestion).isNull()
        assertThat(transport.calls).isEqualTo(0)
    }

    @Test
    fun `nao chama rede sem consentimento lgpd`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(
                GeminiHttpResponse(code = 200, body = "{}"),
            ),
        )
        val provider = provider(transport = transport, consent = false, apiKey = "key-test")

        val suggestion = provider.refine(byteArrayOf(1), OcrFields(), candidates)

        assertThat(suggestion).isNull()
        assertThat(transport.calls).isEqualTo(0)
    }

    @Test
    fun `envia chave no header e payload json valido`() = runTest {
        val transport = FakeTransport(
            responses = mutableListOf(GeminiHttpResponse(code = 200, body = "{}")),
        )
        val provider = provider(transport = transport, consent = true, apiKey = "key-test")

        provider.refine(byteArrayOf(1, 2), OcrFields(cardName = "Pika\"chu"), candidates)

        assertThat(transport.lastApiKey).isEqualTo("key-test")
        val payload = kotlinx.serialization.json.Json.parseToJsonElement(transport.lastPayload!!)
        assertThat(payload.toString()).contains("inline_data")
        assertThat(payload.toString()).contains("responseMimeType")
    }

    private fun provider(
        transport: GeminiHttpTransport,
        consent: Boolean,
        apiKey: String,
    ): GeminiVisionFallbackProvider {
        return GeminiVisionFallbackProvider(
            transport = transport,
            sanitizer = PrivacySanitizer(),
            privacyPolicy = object : RecognitionPrivacyPolicy {
                override suspend fun canSendLowConfidenceImages(): Boolean = consent
            },
            apiKeyProvider = GeminiApiKeyProvider { apiKey },
        )
    }

    private class FakeTransport(
        private val responses: MutableList<GeminiHttpResponse> = mutableListOf(),
        private val errors: MutableList<IOException> = mutableListOf(),
    ) : GeminiHttpTransport {
        var calls = 0
        var lastApiKey: String? = null
        var lastPayload: String? = null

        override fun generateContent(apiKey: String, payload: String): GeminiHttpResponse {
            calls += 1
            lastApiKey = apiKey
            lastPayload = payload
            if (errors.isNotEmpty()) throw errors.removeAt(0)
            if (responses.isEmpty()) return GeminiHttpResponse(500, "")
            return responses.removeAt(0)
        }
    }
}
