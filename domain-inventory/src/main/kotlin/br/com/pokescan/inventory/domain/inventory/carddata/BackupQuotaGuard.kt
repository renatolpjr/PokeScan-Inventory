package br.com.pokescan.inventory.domain.inventory.carddata

import br.com.pokescan.inventory.core.common.ClockProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Estado persistido do limitador/circuito de uma API (sobrevive ao reinício do app). */
data class QuotaState(
    val hourWindowStart: Long = 0L,
    val hourCount: Int = 0,
    val dayWindowStart: Long = 0L,
    val dayCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val openUntil: Long = 0L,
    val reportedRemainingHour: Int? = null,
    val reportedRemainingDay: Int? = null,
)

interface QuotaStateStore {
    suspend fun load(): QuotaState
    suspend fun save(state: QuotaState)
}

/**
 * Limitador + circuit breaker da API de backup.
 *
 * - Cota: no máximo [hourlyLimit] chamadas por hora e [dailyLimit] por dia (janelas fixas a partir
 *   da primeira chamada), com uma folga de [reserve] para não encostar no limite da conta.
 *   Se a própria API informar que restam 0, também bloqueia.
 * - Circuito: [failureThreshold] falhas seguidas abrem o circuito por [openMs]; um 429 abre por
 *   [rateLimitOpenMs] (a API não manda Retry-After). Um sucesso fecha e zera as falhas.
 */
class BackupQuotaGuard(
    private val store: QuotaStateStore,
    private val clock: ClockProvider,
    val hourlyLimit: Int = 100,
    val dailyLimit: Int = 1000,
    private val reserve: Int = 5,
    private val failureThreshold: Int = 3,
    private val openMs: Long = 15 * MINUTE,
    private val rateLimitOpenMs: Long = 60 * MINUTE,
) {
    private val mutex = Mutex()

    /** Reserva uma chamada. Devolve `null` se pode chamar, ou o motivo do bloqueio. */
    suspend fun tryAcquire(): String? = mutex.withLock {
        val now = clock.now()
        var state = rollWindows(store.load(), now)
        val denial = when {
            state.openUntil > now -> "circuito aberto até ${state.openUntil}"
            state.hourCount >= hourlyLimit - reserve -> "limite por hora atingido (${state.hourCount}/$hourlyLimit)"
            state.dayCount >= dailyLimit - reserve -> "limite diário atingido (${state.dayCount}/$dailyLimit)"
            state.reportedRemainingHour != null && state.reportedRemainingHour!! <= 0 -> "API informou cota por hora esgotada"
            state.reportedRemainingDay != null && state.reportedRemainingDay!! <= 0 -> "API informou cota diária esgotada"
            else -> null
        }
        if (denial == null) {
            state = state.copy(hourCount = state.hourCount + 1, dayCount = state.dayCount + 1)
        }
        store.save(state)
        denial
    }

    /** A chamada respondeu (achou ou não a carta): fecha o circuito. */
    suspend fun recordSuccess(remainingHour: Int?, remainingDay: Int?) = mutex.withLock {
        val state = store.load()
        store.save(
            state.copy(
                consecutiveFailures = 0,
                openUntil = 0L,
                reportedRemainingHour = remainingHour ?: state.reportedRemainingHour,
                reportedRemainingDay = remainingDay ?: state.reportedRemainingDay,
            ),
        )
    }

    /** A chamada falhou. Devolve true se o circuito abriu agora. */
    suspend fun recordFailure(kind: FailureKind, remainingHour: Int? = null, remainingDay: Int? = null): Boolean =
        mutex.withLock {
            val now = clock.now()
            val state = store.load()
            val failures = state.consecutiveFailures + 1
            val openFor = when {
                kind == FailureKind.RATE_LIMITED -> rateLimitOpenMs
                kind == FailureKind.UNAUTHORIZED -> rateLimitOpenMs
                failures >= failureThreshold -> openMs
                else -> 0L
            }
            val opened = openFor > 0 && state.openUntil <= now
            store.save(
                state.copy(
                    consecutiveFailures = failures,
                    openUntil = if (openFor > 0) maxOf(state.openUntil, now + openFor) else state.openUntil,
                    reportedRemainingHour = if (kind == FailureKind.RATE_LIMITED) 0 else remainingHour ?: state.reportedRemainingHour,
                    reportedRemainingDay = remainingDay ?: state.reportedRemainingDay,
                ),
            )
            opened
        }

    suspend fun snapshot(): QuotaState = mutex.withLock { rollWindows(store.load(), clock.now()) }

    /**
     * Quando a próxima chamada deve ser liberada: agora (se nada bloqueia), o fim do circuito
     * aberto, ou o fim da janela (hora/dia) que esgotou. Serve para agendar a retomada.
     */
    suspend fun nextAvailableAt(): Long = mutex.withLock {
        val now = clock.now()
        val s = rollWindows(store.load(), now)
        var at = now
        if (s.openUntil > at) at = s.openUntil
        if (s.hourCount >= hourlyLimit - reserve || (s.reportedRemainingHour ?: 1) <= 0) {
            at = maxOf(at, s.hourWindowStart + HOUR)
        }
        if (s.dayCount >= dailyLimit - reserve || (s.reportedRemainingDay ?: 1) <= 0) {
            at = maxOf(at, s.dayWindowStart + DAY)
        }
        at
    }

    /** Reinicia as janelas vencidas (e o "restante" informado pela API, que era daquela janela). */
    private fun rollWindows(state: QuotaState, now: Long): QuotaState {
        var s = state
        if (now - s.hourWindowStart >= HOUR || s.hourWindowStart > now) {
            s = s.copy(hourWindowStart = now, hourCount = 0, reportedRemainingHour = null)
        }
        if (now - s.dayWindowStart >= DAY || s.dayWindowStart > now) {
            s = s.copy(dayWindowStart = now, dayCount = 0, reportedRemainingDay = null)
        }
        return s
    }

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
