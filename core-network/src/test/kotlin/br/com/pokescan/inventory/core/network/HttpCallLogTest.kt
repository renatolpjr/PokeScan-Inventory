package br.com.pokescan.inventory.core.network

import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test
import java.util.Base64

class HttpCallLogTest {

    @Test
    fun `decodifica o codigo Base64 do MYP e tira chaves da URL`() {
        val b64 = Base64.getEncoder().encodeToString("pokemon_csv95c_246/208".toByteArray())
        val url = "https://mypcards.com/api/v1/pokemon/precos/$b64".toHttpUrl()
        assertThat(HttpCallLog.decodeCardCode(url)).isEqualTo("pokemon_csv95c_246/208")
        assertThat(HttpCallLog.decodeCardCode("https://api.tcgdex.net/v2/en/sets/sv03".toHttpUrl())).isNull()
        val secret = "https://x.test/a?api_key=abc&q=eevee".toHttpUrl()
        assertThat(HttpCallLog.redact(secret)).doesNotContain("abc")
        assertThat(HttpCallLog.redact(secret)).contains("q=eevee")
    }

    @Test
    fun `interceptor registra status tempo e corpo truncado sem cabecalhos`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody("x".repeat(5000)))
        server.start()
        val logs = mutableListOf<HttpCallLog>()
        val client = OkHttpClient.Builder()
            .addInterceptor { it.proceed(it.request().newBuilder().header("X-Api-Token", "segredo").build()) }
            .addInterceptor(HttpCallLogInterceptor("MYP Cards") { logs += it })
            .build()
        val b64 = Base64.getEncoder().encodeToString("pokemon_30thc_036/103".toByteArray())
        client.newCall(Request.Builder().url(server.url("/api/v1/pokemon/precos/$b64")).build()).execute().close()
        server.shutdown()

        val log = logs.single()
        assertThat(log.status).isEqualTo(200)
        assertThat(log.shortPath).isEqualTo("pokemon/precos/pokemon_30thc_036/103")
        assertThat(log.bodyTruncated).isTrue()
        assertThat(log.body!!.length).isEqualTo(4096)
        val detail = log.detail()
        assertThat(detail).contains(HttpCallLog.SECTION_REQUEST)
        assertThat(detail).contains(HttpCallLog.SECTION_RESPONSE)
        assertThat(detail).contains(HttpCallLog.SECTION_TIME)
        assertThat(detail).doesNotContain("segredo")
        assertThat(log.summary()).startsWith("GET pokemon/precos/pokemon_30thc_036/103 → 200")
    }
}
