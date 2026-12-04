package br.com.pokescan.inventory.data.inventory.pricing

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * O MYP Cards limita por IP e por rota: 10 requisições por minuto sem token e 60 com token.
 * Este limitador espaça as chamadas de cada rota (com folga) para nunca receber 429.
 */
class MypRateLimiter(
    private val hasToken: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val lastCall = mutableMapOf<String, Long>()

    suspend fun <T> withPermit(route: String, block: suspend () -> T): T {
        mutex.withLock {
            val interval = if (hasToken()) INTERVAL_WITH_TOKEN_MS else INTERVAL_NO_TOKEN_MS
            val previous = lastCall[route]
            if (previous != null) {
                val wait = previous + interval - now()
                if (wait > 0) sleep(wait)
            }
            lastCall[route] = now()
        }
        return block()
    }

    /** Depois de um 429: segura a rota pela janela inteira (60 s). */
    suspend fun penalize(route: String) {
        mutex.withLock { lastCall[route] = now() + PENALTY_MS - INTERVAL_NO_TOKEN_MS }
    }

    companion object {
        const val INTERVAL_NO_TOKEN_MS = 6_200L
        const val INTERVAL_WITH_TOKEN_MS = 1_050L
        const val PENALTY_MS = 61_000L
    }
}
