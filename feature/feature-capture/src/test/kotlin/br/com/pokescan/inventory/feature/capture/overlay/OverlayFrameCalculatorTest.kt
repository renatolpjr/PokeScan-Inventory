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
    fun `em tela estreita a largura e o fator limitante`() {
        val frame = sut.calculate(
            screenWidthDp = 411f,
            screenHeightDp = 891f,
            insetTopDp = 0f,
            insetBottomDp = 0f,
        )

        // Em proporcao 63:88 a altura desejada (78% da tela) exigiria mais largura
        // do que a tela oferece, entao a largura passa a limitar a moldura.
        assertThat(frame.widthDp).isWithin(0.5f).of(411f * 0.94f)
        assertThat(frame.widthDp / frame.heightDp).isWithin(0.001f).of(63f / 88f)
        assertThat(frame.heightDp).isLessThan(891f * 0.78f)
    }

    @Test
    fun `em tela larga a altura ocupa 78 porcento da area util`() {
        val frame = sut.calculate(
            screenWidthDp = 900f,
            screenHeightDp = 800f,
            insetTopDp = 0f,
            insetBottomDp = 0f,
        )

        assertThat(frame.heightDp / 800f).isWithin(0.01f).of(0.78f)
        assertThat(frame.widthDp / frame.heightDp).isWithin(0.001f).of(63f / 88f)
    }
}
