package br.com.pokescan.inventory.feature.capture.camera

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LuminanceStabilityDetectorTest {
    @Test
    fun `detecta estabilidade para luminancia com baixa variancia`() {
        val sut = LuminanceStabilityDetector(maxHistory = 5, meanDeltaThreshold = 1.5)

        listOf(120.0, 120.2, 119.8, 120.1, 120.0).forEach { sut.update(it) }

        assertThat(sut.update(120.1)).isTrue()
    }

    @Test
    fun `detecta instabilidade para variacao alta`() {
        val sut = LuminanceStabilityDetector(maxHistory = 5, meanDeltaThreshold = 1.5)

        listOf(100.0, 130.0, 90.0, 140.0, 80.0).forEach { sut.update(it) }

        assertThat(sut.update(150.0)).isFalse()
    }
}
