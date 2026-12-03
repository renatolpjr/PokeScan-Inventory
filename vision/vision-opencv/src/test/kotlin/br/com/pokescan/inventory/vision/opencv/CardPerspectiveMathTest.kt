package br.com.pokescan.inventory.vision.opencv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardPerspectiveMathTest {

    @Test
    fun `ordena vertices no formato TL TR BR BL`() {
        val points = listOf(
            QuadPoint(90.0, 20.0), // TR
            QuadPoint(10.0, 10.0), // TL
            QuadPoint(95.0, 130.0), // BR
            QuadPoint(5.0, 120.0), // BL
        )

        val ordered = CardPerspectiveMath.orderVertices(points)

        assertThat(ordered).isNotNull()
        assertThat(ordered!![0]).isEqualTo(QuadPoint(10.0, 10.0))
        assertThat(ordered[1]).isEqualTo(QuadPoint(90.0, 20.0))
        assertThat(ordered[2]).isEqualTo(QuadPoint(95.0, 130.0))
        assertThat(ordered[3]).isEqualTo(QuadPoint(5.0, 120.0))
    }

    @Test
    fun `valida area minima proporcional`() {
        val pass = CardPerspectiveMath.isAreaAboveMinimum(
            contourArea = 20_000.0,
            imageWidth = 1000,
            imageHeight = 1000,
            minAreaRatio = 0.01,
        )
        val fail = CardPerspectiveMath.isAreaAboveMinimum(
            contourArea = 5_000.0,
            imageWidth = 1000,
            imageHeight = 1000,
            minAreaRatio = 0.01,
        )

        assertThat(pass).isTrue()
        assertThat(fail).isFalse()
    }

    @Test
    fun `calcula destino do warp com ratio 63 por 88`() {
        val ordered = listOf(
            QuadPoint(0.0, 0.0),
            QuadPoint(63.0, 0.0),
            QuadPoint(63.0, 88.0),
            QuadPoint(0.0, 88.0),
        )

        val destination = CardPerspectiveMath.computeWarpDestination(ordered, targetRatio = 63.0 / 88.0)

        assertThat(destination.width).isEqualTo(63)
        assertThat(destination.height).isEqualTo(88)
    }

    @Test
    fun `escolhe fallback quando warp nao estiver disponivel`() {
        assertThat(OpenCvPreprocessDecision.choosePath(opencvReady = true, hasWarp = false))
            .isEqualTo(br.com.pokescan.inventory.domain.recognition.model.PreprocessPath.CENTER_CROP_FALLBACK)
        assertThat(OpenCvPreprocessDecision.choosePath(opencvReady = false, hasWarp = true))
            .isEqualTo(br.com.pokescan.inventory.domain.recognition.model.PreprocessPath.CENTER_CROP_FALLBACK)
    }
}
