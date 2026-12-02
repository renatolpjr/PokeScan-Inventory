package br.com.pokescan.inventory.feature.capture.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OverlayFrameCalculatorTest {
    private val sut = OverlayFrameCalculator()

    @Test
    fun `calcula moldura centralizada mantendo proporcao 63x88`() {
        val frame = sut.calculate(
            screenWidthDp = 360f,
            screenHeightDp = 800f,
            insetTopDp = 24f,
            insetBottomDp = 24f,
        )

        val ratio = frame.widthDp / frame.heightDp
        assertThat(ratio).isWithin(0.001f).of(63f / 88f)
        assertThat(frame.leftDp).isWithin(0.5f).of((360f - frame.widthDp) / 2f)
    }

    @Test
    fun `respeita insets e limita largura em telas pequenas`() {
        val frame = sut.calculate(
            screenWidthDp = 320f,
            screenHeightDp = 568f,
            insetTopDp = 32f,
            insetBottomDp = 16f,
        )

        assertThat(frame.topDp).isAtLeast(32f)
        assertThat(frame.widthDp).isAtMost(320f * 0.94f)
        assertThat(frame.topDp + frame.heightDp).isAtMost(568f - 16f)
    }

    @Test
    fun `ocupa aproximadamente 78 porcento da area util`() {
        val frame = sut.calculate(
            screenWidthDp = 411f,
            screenHeightDp = 891f,
            insetTopDp = 0f,
            insetBottomDp = 0f,
        )
        val safeHeight = 891f
        assertThat(frame.heightDp / safeHeight).isWithin(0.15f).of(0.78f)
    }
}
