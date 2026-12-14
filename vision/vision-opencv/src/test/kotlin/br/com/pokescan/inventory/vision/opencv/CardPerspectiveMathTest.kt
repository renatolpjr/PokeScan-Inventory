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

    private val ratio = 63.0 / 88.0

    /** Carta 630×880 em pé numa foto 1500×2000, cantos no sentido do contorno. */
    private val card = listOf(QuadPoint(400.0, 500.0), QuadPoint(1030.0, 500.0), QuadPoint(1030.0, 1380.0), QuadPoint(400.0, 1380.0))

    @Test
    fun `proporcao do quadrilatero independe da orientacao`() {
        assertThat(CardPerspectiveMath.quadAspectRatio(card)).isWithin(1e-9).of(ratio)
        val deitada = listOf(QuadPoint(0.0, 0.0), QuadPoint(880.0, 0.0), QuadPoint(880.0, 630.0), QuadPoint(0.0, 630.0))
        assertThat(CardPerspectiveMath.quadAspectRatio(deitada)).isWithin(1e-9).of(ratio)
        assertThat(CardPerspectiveMath.quadAspectRatio(card.take(3))).isEqualTo(0.0)
    }

    @Test
    fun `aceita carta e prefere a maior com proporcao certa`() {
        val area = 630.0 * 880.0
        val score = CardPerspectiveMath.cardQuadScore(card, area, 1500, 2000, ratio)
        assertThat(score).isNotNull()
        val menor = card.map { QuadPoint(it.x * 0.8, it.y * 0.8) }
        val scoreMenor = CardPerspectiveMath.cardQuadScore(menor, area * 0.64, 1500, 2000, ratio)
        assertThat(scoreMenor).isNotNull()
        assertThat(score!!).isGreaterThan(scoreMenor!!)
    }

    @Test
    fun `rejeita proporcao errada, contorno vazado e area fora da faixa`() {
        val quadrado = listOf(QuadPoint(0.0, 0.0), QuadPoint(900.0, 0.0), QuadPoint(900.0, 900.0), QuadPoint(0.0, 900.0))
        assertThat(CardPerspectiveMath.cardQuadScore(quadrado, 900.0 * 900.0, 1500, 2000, ratio)).isNull()
        // Contorno em "L" fechado pelo casco convexo: preenche só 60% do quadrilátero.
        assertThat(CardPerspectiveMath.cardQuadScore(card, 0.6 * 630 * 880, 1500, 2000, ratio)).isNull()
        // A foto inteira (moldura da imagem) e um recorte minúsculo.
        assertThat(CardPerspectiveMath.cardQuadScore(card, 0.99 * 1500 * 2000, 1500, 2000, ratio)).isNull()
        assertThat(CardPerspectiveMath.cardQuadScore(card, 1000.0, 1500, 2000, ratio)).isNull()
    }

    @Test
    fun `limiares do Canny acompanham a mediana e a mediana do histograma`() {
        val (lowClaro, highClaro) = CardPerspectiveMath.cannyThresholds(200.0)
        assertThat(lowClaro).isWithin(1e-9).of(66.0)
        assertThat(highClaro).isWithin(1e-9).of(173.0)
        val (lowEscuro, _) = CardPerspectiveMath.cannyThresholds(5.0)
        assertThat(lowEscuro).isEqualTo(10.0)

        val histogram = LongArray(256).also { it[10] = 3; it[200] = 2 }
        assertThat(CardPerspectiveMath.histogramMedian(histogram)).isEqualTo(10.0)
        assertThat(CardPerspectiveMath.histogramMedian(LongArray(256))).isEqualTo(0.0)
    }
}
