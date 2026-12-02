package br.com.pokescan.inventory.feature.capture.burst

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BurstCaptureDebouncerTest {
    @Test
    fun `captura apenas apos intervalo minimo`() {
        val sut = BurstCaptureDebouncer(minIntervalMs = 1200)

        assertThat(sut.shouldCapture(1000, isStable = true)).isTrue()
        assertThat(sut.shouldCapture(1500, isStable = true)).isFalse()
        assertThat(sut.shouldCapture(2201, isStable = true)).isTrue()
    }

    @Test
    fun `nunca captura quando instavel`() {
        val sut = BurstCaptureDebouncer(minIntervalMs = 500)

        assertThat(sut.shouldCapture(1000, isStable = false)).isFalse()
        assertThat(sut.shouldCapture(2000, isStable = false)).isFalse()
    }
}
