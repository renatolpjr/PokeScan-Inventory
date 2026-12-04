package br.com.pokescan.inventory.core.network

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.Base64

/**
 * Uma chamada HTTP para o registro do app (Ajustes → Registros).
 *
 * Nunca guarda cabeçalhos (é neles que vão `X-Api-Token` e `X-API-Key`) e tira da URL qualquer
 * parâmetro com cara de chave ou token.
 */
data class HttpCallLog(
    /** Nome do serviço: "MYP Cards", "PokéWallet", "TCGdex". */
    val service: String,
    val method: String,
    /** URL sem chave/token. */
    val url: String,
    /** Caminho curto para a linha do registro, ex.: `pokemon/precos/pokemon_csv95c_246/208`. */
    val shortPath: String,
    /** Código Base64 da URL decodificado (MYP Cards), quando houver. */
    val decodedCode: String?,
    /** `null` quando a chamada falhou sem resposta (rede, timeout). */
    val status: Int?,
    val durationMs: Long,
    val fromCache: Boolean,
    val contentType: String?,
    /** Corpo da resposta truncado em [HttpCallLogInterceptor.maxBodyBytes]. */
    val body: String?,
    val bodyTruncated: Boolean,
    val error: String?,
) {
    val success: Boolean get() = status != null && status in 200..299

    /** "GET pokemon/precos/pokemon_csv95c_246/208 → 200 (240 ms)". */
    fun summary(): String {
        val result = status?.toString() ?: "falha"
        val cache = if (fromCache) ", cache" else ""
        return "$method $shortPath → $result ($durationMs ms$cache)"
    }

    /**
     * Texto com as seções que a tela de registros mostra separadas (Requisição, Resposta, Tempo).
     * [context] vem antes, sem título (tentativa, variação do código...).
     */
    fun detail(context: String? = null): String = buildString {
        context?.takeIf { it.isNotBlank() }?.let { append(it.trim()).append("\n\n") }
        append(SECTION_REQUEST).append('\n')
        append("$method $url\n")
        decodedCode?.let { append("Código: $it\n") }
        append("Serviço: $service\n\n")
        append(SECTION_RESPONSE).append('\n')
        append("Status: ${status?.toString() ?: "sem resposta"}\n")
        contentType?.let { append("Tipo: $it\n") }
        error?.let { append("Erro: $it\n") }
        if (!body.isNullOrEmpty()) {
            append('\n').append(body)
            if (bodyTruncated) append("\n… (corpo truncado em ${HttpCallLogInterceptor.DEFAULT_MAX_BODY_BYTES / 1024} KB)")
            append('\n')
        }
        append('\n').append(SECTION_TIME).append('\n')
        append("$durationMs ms")
        if (fromCache) append(" (resposta do cache HTTP)")
    }

    companion object {
        const val SECTION_REQUEST = "## Requisição"
        const val SECTION_RESPONSE = "## Resposta"
        const val SECTION_TIME = "## Tempo"

        private val SECRET_PARAM = Regex("(?i)(key|token|secret|password|auth)")

        fun redact(url: HttpUrl): String {
            val names = url.queryParameterNames.filter { SECRET_PARAM.containsMatchIn(it) }
            if (names.isEmpty()) return url.toString()
            val builder = url.newBuilder()
            names.forEach { builder.setQueryParameter(it, "***") }
            return builder.build().toString()
        }

        /**
         * Decodifica o último segmento quando é Base64 de um código de carta (`pokemon_…`), como
         * em `GET /pokemon/precos/{base64}` do MYP Cards.
         */
        fun decodeCardCode(url: HttpUrl): String? {
            val last = url.pathSegments.lastOrNull()?.takeIf { it.length >= 8 } ?: return null
            if (!BASE64.matches(last)) return null
            val decoded = runCatching { String(Base64.getDecoder().decode(last), Charsets.UTF_8) }.getOrNull()
                ?: runCatching { String(Base64.getUrlDecoder().decode(last), Charsets.UTF_8) }.getOrNull()
                ?: return null
            return decoded.takeIf { CARD_CODE.matches(it) }
        }

        private val BASE64 = Regex("^[A-Za-z0-9+/_-]+={0,2}$")
        private val CARD_CODE = Regex("^[a-z]+_[^\\s]+$")
    }
}

/**
 * Interceptor que mede e descreve cada chamada e entrega o [HttpCallLog] a [sink]
 * (que grava no registro do app de forma assíncrona). Falhas do [sink] são ignoradas.
 */
class HttpCallLogInterceptor(
    private val service: String,
    private val maxBodyBytes: Long = DEFAULT_MAX_BODY_BYTES,
    private val sink: (HttpCallLog) -> Unit,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = HttpCallLog.redact(request.url)
        val code = HttpCallLog.decodeCardCode(request.url)
        val path = shortPath(request.url, code)
        val start = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            emit(
                HttpCallLog(
                    service = service,
                    method = request.method,
                    url = url,
                    shortPath = path,
                    decodedCode = code,
                    status = null,
                    durationMs = elapsedMs(start),
                    fromCache = false,
                    contentType = null,
                    body = null,
                    bodyTruncated = false,
                    error = "${e.javaClass.simpleName}: ${e.message.orEmpty()}",
                ),
            )
            throw e
        }
        val duration = elapsedMs(start)
        val contentType = response.body?.contentType()?.toString()
        val textual = contentType == null || TEXTUAL.any { contentType.contains(it, ignoreCase = true) }
        var body: String? = null
        var truncated = false
        if (textual) {
            runCatching {
                val peek = response.peekBody(maxBodyBytes + 1).string()
                truncated = peek.length > maxBodyBytes
                body = if (truncated) peek.take(maxBodyBytes.toInt()) else peek
            }
        } else {
            body = "(conteúdo binário: $contentType, ${response.body?.contentLength() ?: -1} bytes)"
        }
        emit(
            HttpCallLog(
                service = service,
                method = request.method,
                url = url,
                shortPath = path,
                decodedCode = code,
                status = response.code,
                durationMs = duration,
                fromCache = response.networkResponse == null && response.cacheResponse != null,
                contentType = contentType,
                body = body,
                bodyTruncated = truncated,
                error = null,
            ),
        )
        return response
    }

    private fun emit(log: HttpCallLog) {
        runCatching { sink(log) }
    }

    private fun elapsedMs(start: Long) = (System.nanoTime() - start) / 1_000_000

    private fun shortPath(url: HttpUrl, code: String?): String {
        val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        // "/api/v1/..." do MYP Cards: o prefixo não ajuda na leitura.
        if (segments.size > 2 && segments[0] == "api" && segments[1].matches(Regex("v\\d+"))) {
            segments.removeAt(0)
            segments.removeAt(0)
        }
        if (code != null && segments.isNotEmpty()) segments[segments.lastIndex] = code
        val query = url.query?.let { "?" + HttpCallLog.redact(url).substringAfter('?') }.orEmpty()
        return segments.joinToString("/") + query
    }

    companion object {
        const val DEFAULT_MAX_BODY_BYTES = 4L * 1024L
        private val TEXTUAL = listOf("json", "text", "xml", "html", "javascript")
    }
}
