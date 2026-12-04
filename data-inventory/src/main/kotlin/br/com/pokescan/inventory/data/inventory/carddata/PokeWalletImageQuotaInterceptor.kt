package br.com.pokescan.inventory.data.inventory.carddata

import br.com.pokescan.inventory.core.network.NetworkFactory
import br.com.pokescan.inventory.domain.inventory.carddata.BackupQuotaGuard
import br.com.pokescan.inventory.domain.inventory.carddata.FailureKind
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Cada download de imagem da PokéWallet (`/images/{id}`) conta 1 na cota (conferido em 04/12/2026
 * pelos cabeçalhos `X-RateLimit-Remaining-*`). Este interceptor passa esses downloads pelo
 * [BackupQuotaGuard]: sem cota, responde 429 localmente sem ir à rede; com resposta, registra o
 * restante informado pela API. Outras URLs passam direto.
 *
 * Roda nas threads do OkHttp (nunca na principal), por isso o `runBlocking` curto é aceitável.
 */
class PokeWalletImageQuotaInterceptor(private val guard: BackupQuotaGuard) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != NetworkFactory.POKEWALLET_HOST || request.url.encodedPath.startsWith("/images/").not()) {
            return chain.proceed(request)
        }
        val denial = runBlocking { guard.tryAcquire() }
        if (denial != null) {
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(429)
                .message("Cota da PokéWallet: $denial")
                .body("".toResponseBody(null))
                .build()
        }
        val response = chain.proceed(request)
        val hour = response.header("X-RateLimit-Remaining-Hour")?.toIntOrNull()
        val day = response.header("X-RateLimit-Remaining-Day")?.toIntOrNull()
        runBlocking {
            when {
                response.isSuccessful || response.code == 404 -> guard.recordSuccess(hour, day)
                response.code == 429 -> guard.recordFailure(FailureKind.RATE_LIMITED, hour, day)
                response.code == 401 || response.code == 403 -> guard.recordFailure(FailureKind.UNAUTHORIZED, hour, day)
                response.code >= 500 -> guard.recordFailure(FailureKind.SERVER, hour, day)
                else -> guard.recordSuccess(hour, day)
            }
        }
        return response
    }
}
