package br.com.pokescan.inventory.core.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class TcgdexApiTest {
    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `busca sets e envia user agent`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                [{"id":"sv01","name":"Scarlet","logo":"l","symbol":"s","cardCount":{"total":258,"official":198}}]
                """.trimIndent(),
            ),
        )

        val client = NetworkFactory.createOkHttpClient(createTempDir(), isDebug = true, userAgent = "PokeScanTest/1.0")
        val api = NetworkFactory.createApi(server.url("/").toString(), client)

        val result = api.getSets("pt-br")

        val request = server.takeRequest()
        assertThat(request.path).isEqualTo("/v2/pt-br/sets")
        assertThat(request.getHeader("User-Agent")).isEqualTo("PokeScanTest/1.0")
        assertThat(result).hasSize(1)
        assertThat(result.first().id).isEqualTo("sv01")
    }

    @Test
    fun `busca cards por set`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                [{"id":"sv01-001","localId":"001","name":"Bulbasaur","set":{"id":"sv01","name":"Scarlet"}}]
                """.trimIndent(),
            ),
        )

        val api = NetworkFactory.createApi(
            server.url("/").toString(),
            NetworkFactory.createOkHttpClient(createTempDir(), isDebug = false),
        )

        val result = api.getCardsBySet("pt-br", "sv01")
        val request = server.takeRequest()

        assertThat(request.path).isEqualTo("/v2/pt-br/cards?set=sv01")
        assertThat(result.first().id).isEqualTo("sv01-001")
        assertThat(result.first().set.id).isEqualTo("sv01")
    }
}
