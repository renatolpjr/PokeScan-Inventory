package br.com.pokescan.inventory.domain.inventory.carddata

import br.com.pokescan.inventory.core.common.ClockProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BackupQuotaGuardTest {

    private class MemoryStore : QuotaStateStore {
        var state = QuotaState()
        override suspend fun load() = state
        override suspend fun save(state: QuotaState) {
            this.state = state
        }
    }

    private var now = 1_000_000L
    private val clock = ClockProvider { now }

    @Test
    fun `respeita o limite por hora com folga e libera na hora seguinte`() = runTest {
        val guard = BackupQuotaGuard(MemoryStore(), clock, hourlyLimit = 10, dailyLimit = 100, reserve = 2)
        repeat(8) { assertThat(guard.tryAcquire()).isNull() }
        assertThat(guard.tryAcquire()).contains("hora")

        now += BackupQuotaGuard.HOUR
        assertThat(guard.tryAcquire()).isNull()
    }

    @Test
    fun `limite diario`() = runTest {
        val guard = BackupQuotaGuard(MemoryStore(), clock, hourlyLimit = 100, dailyLimit = 5, reserve = 0)
        repeat(5) {
            assertThat(guard.tryAcquire()).isNull()
            now += BackupQuotaGuard.HOUR
        }
        assertThat(guard.tryAcquire()).contains("diário")
    }

    @Test
    fun `tres falhas seguidas abrem o circuito e ele reabre depois`() = runTest {
        val guard = BackupQuotaGuard(MemoryStore(), clock, failureThreshold = 3, openMs = 15 * BackupQuotaGuard.MINUTE)
        assertThat(guard.recordFailure(FailureKind.TIMEOUT)).isFalse()
        assertThat(guard.recordFailure(FailureKind.SERVER)).isFalse()
        assertThat(guard.recordFailure(FailureKind.NETWORK)).isTrue()
        assertThat(guard.tryAcquire()).contains("circuito")

        now += 16 * BackupQuotaGuard.MINUTE
        assertThat(guard.tryAcquire()).isNull()
    }

    @Test
    fun `429 abre o circuito na hora e sucesso zera as falhas`() = runTest {
        val guard = BackupQuotaGuard(MemoryStore(), clock)
        assertThat(guard.recordFailure(FailureKind.RATE_LIMITED)).isTrue()
        assertThat(guard.tryAcquire()).isNotNull()

        now += 61 * BackupQuotaGuard.MINUTE
        guard.recordSuccess(remainingHour = 90, remainingDay = 900)
        assertThat(guard.tryAcquire()).isNull()
        assertThat(guard.snapshot().consecutiveFailures).isEqualTo(0)
    }

    @Test
    fun `proxima liberacao e o fim da janela da hora ou do circuito`() = runTest {
        now = 10 * BackupQuotaGuard.HOUR
        val guard = BackupQuotaGuard(MemoryStore(), clock, hourlyLimit = 3, dailyLimit = 100, reserve = 0)
        assertThat(guard.nextAvailableAt()).isEqualTo(now)
        val start = now
        repeat(3) { guard.tryAcquire() }
        now += 10 * BackupQuotaGuard.MINUTE
        assertThat(guard.nextAvailableAt()).isEqualTo(start + BackupQuotaGuard.HOUR)

        guard.recordFailure(FailureKind.RATE_LIMITED)
        assertThat(guard.nextAvailableAt()).isEqualTo(now + 60 * BackupQuotaGuard.MINUTE)
    }

    @Test
    fun `cota esgotada informada pela API bloqueia`() = runTest {
        val guard = BackupQuotaGuard(MemoryStore(), clock)
        assertThat(guard.tryAcquire()).isNull()
        guard.recordSuccess(remainingHour = 0, remainingDay = 500)
        assertThat(guard.tryAcquire()).contains("API")
    }
}
