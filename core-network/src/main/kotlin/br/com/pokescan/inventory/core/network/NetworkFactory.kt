package br.com.pokescan.inventory.core.network

import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.Retrofit
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType

object NetworkFactory {
    fun createOkHttpClient(
        cacheDir: File,
        isDebug: Boolean,
        userAgent: String = "PokeScanInventory/1.0",
    ): OkHttpClient {
        val cache = Cache(File(cacheDir, "http_cache"), 20L * 1024L * 1024L)
        val userAgentInterceptor = Interceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", userAgent)
                .build()
            chain.proceed(request)
        }

        return OkHttpClient.Builder()
            .cache(cache)
            .addInterceptor(userAgentInterceptor)
            .apply {
                if (isDebug) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC },
                    )
                }
            }
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun createApi(baseUrl: String, client: OkHttpClient): TcgdexApi =
        retrofit(baseUrl, client).create(TcgdexApi::class.java)

    const val MYP_CARDS_BASE_URL = "https://mypcards.com/api/v1/"

    /**
     * Cliente do MYP Cards. [tokenProvider] devolve o token opcional (header `X-Api-Token`, que
     * sobe o limite de 10 para 60 requisições por minuto); é lido a cada requisição.
     */
    fun createMypCardsApi(
        client: OkHttpClient,
        tokenProvider: () -> String?,
        callLog: Interceptor? = null,
        baseUrl: String = MYP_CARDS_BASE_URL,
    ): MypCardsApi {
        val withToken = client.newBuilder()
            .addInterceptor { chain ->
                val token = tokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
                val request = if (token == null) {
                    chain.request()
                } else {
                    chain.request().newBuilder().header("X-Api-Token", token).build()
                }
                chain.proceed(request)
            }
            .apply { callLog?.let(::addInterceptor) }
            .build()
        return retrofit(baseUrl, withToken).create(MypCardsApi::class.java)
    }

    const val POKEWALLET_BASE_URL = "https://api.pokewallet.io/"

    /** Cliente da TCGdex para consultas interativas: desiste em [timeoutSeconds] (padrão 4 s). */
    fun createFastTcgdexApi(
        client: OkHttpClient,
        timeoutSeconds: Long = 4,
        baseUrl: String = TCGDEX_BASE_URL,
        callLog: Interceptor? = null,
    ): TcgdexApi {
        val fast = client.newBuilder()
            .apply { callLog?.let(::addInterceptor) }
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .build()
        return createApi(baseUrl, fast)
    }

    const val TCGDEX_BASE_URL = "https://api.tcgdex.net/"

    /**
     * Cliente da PokéWallet. [keyProvider] devolve a chave (cabeçalho `X-API-Key`), lida a cada
     * requisição; sem chave a requisição segue sem o cabeçalho e a API responde 401.
     */
    fun createPokeWalletApi(
        client: OkHttpClient,
        keyProvider: () -> String?,
        timeoutSeconds: Long = 6,
        baseUrl: String = POKEWALLET_BASE_URL,
        callLog: Interceptor? = null,
    ): PokeWalletApi {
        val withKey = client.newBuilder()
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .addInterceptor(pokeWalletKeyInterceptor(keyProvider))
            .apply { callLog?.let(::addInterceptor) }
            .build()
        return retrofit(baseUrl, withKey).create(PokeWalletApi::class.java)
    }

    /** Interceptor que põe `X-API-Key` só nas chamadas à PokéWallet (também serve para baixar imagens). */
    fun pokeWalletKeyInterceptor(keyProvider: () -> String?): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val key = keyProvider()?.trim()?.takeIf { it.isNotEmpty() }
        if (key == null || request.url.host != POKEWALLET_HOST) {
            chain.proceed(request)
        } else {
            chain.proceed(request.newBuilder().header("X-API-Key", key).build())
        }
    }

    const val POKEWALLET_HOST = "api.pokewallet.io"

    /** Chave da PokéWallet vinda do `local.properties` no build (vazia se não houver). */
    val buildPokeWalletKey: String? get() = BuildConfig.POKEWALLET_API_KEY.takeIf { it.isNotBlank() }

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
