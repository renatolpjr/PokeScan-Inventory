package br.com.pokescan.inventory.vision.opencv

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class QuadPoint(
    val x: Double,
    val y: Double,
)

data class WarpDestination(
    val width: Int,
    val height: Int,
)

object CardPerspectiveMath {

    fun orderVertices(points: List<QuadPoint>): List<QuadPoint>? {
        if (points.size != 4) return null

        val sortedByY = points.sortedBy { it.y }
        val top = sortedByY.take(2).sortedBy { it.x }
        val bottom = sortedByY.takeLast(2).sortedBy { it.x }

        val tl = top[0]
        val tr = top[1]
        val bl = bottom[0]
        val br = bottom[1]

        val area = polygonArea(listOf(tl, tr, br, bl))
        if (area <= 0.0) return null

        return listOf(tl, tr, br, bl)
    }

    fun isAreaAboveMinimum(
        contourArea: Double,
        imageWidth: Int,
        imageHeight: Int,
        minAreaRatio: Double,
    ): Boolean {
        if (imageWidth <= 0 || imageHeight <= 0) return false
        if (minAreaRatio <= 0.0) return contourArea > 0.0
        val minArea = imageWidth.toDouble() * imageHeight.toDouble() * minAreaRatio
        return contourArea >= minArea
    }

    fun computeWarpDestination(
        orderedVertices: List<QuadPoint>,
        targetRatio: Double,
    ): WarpDestination {
        require(orderedVertices.size == 4) { "São esperados 4 vértices ordenados" }

        val tl = orderedVertices[0]
        val tr = orderedVertices[1]
        val br = orderedVertices[2]
        val bl = orderedVertices[3]

        val topWidth = distance(tl, tr)
        val bottomWidth = distance(bl, br)
        val leftHeight = distance(tl, bl)
        val rightHeight = distance(tr, br)

        var width = max(topWidth, bottomWidth).coerceAtLeast(1.0)
        var height = max(leftHeight, rightHeight).coerceAtLeast(1.0)

        val currentRatio = width / height
        if (abs(currentRatio - targetRatio) > 1e-6) {
            if (currentRatio > targetRatio) {
                height = width / targetRatio
            } else {
                width = height * targetRatio
            }
        }

        return WarpDestination(
            width = width.roundToInt().coerceAtLeast(1),
            height = height.roundToInt().coerceAtLeast(1),
        )
    }

    /**
     * Proporção (lado menor / lado maior) de um quadrilátero, pela média dos lados opostos.
     * Independe da ordem dos cantos (desde que sigam o contorno).
     */
    fun quadAspectRatio(points: List<QuadPoint>): Double {
        if (points.size != 4) return 0.0
        val sides = (0 until 4).map { distance(points[it], points[(it + 1) % 4]) }
        val a = (sides[0] + sides[2]) / 2
        val b = (sides[1] + sides[3]) / 2
        if (a <= 0.0 || b <= 0.0) return 0.0
        return min(a, b) / max(a, b)
    }

    /**
     * Pontuação de um quadrilátero candidato a carta, ou null se não parece uma carta:
     * proporção 63:88 com tolerância [ratioTolerance] (absoluta), área entre [minAreaRatio] e
     * [maxAreaRatio] da foto e contorno que preenche o quadrilátero ([minFill]: descarta formas em
     * "L" ou com reentrâncias que o casco convexo fechou). Maior área e proporção mais próxima vencem.
     */
    fun cardQuadScore(
        points: List<QuadPoint>,
        contourArea: Double,
        imageWidth: Int,
        imageHeight: Int,
        targetRatio: Double,
        minAreaRatio: Double = ROBUST_MIN_AREA,
        maxAreaRatio: Double = ROBUST_MAX_AREA,
        ratioTolerance: Double = ROBUST_RATIO_TOLERANCE,
        minFill: Double = ROBUST_MIN_FILL,
    ): Double? {
        if (points.size != 4 || imageWidth <= 0 || imageHeight <= 0) return null
        val imageArea = imageWidth.toDouble() * imageHeight
        if (contourArea < minAreaRatio * imageArea || contourArea > maxAreaRatio * imageArea) return null
        val ratio = quadAspectRatio(points)
        val ratioError = abs(ratio - targetRatio)
        if (ratioError > ratioTolerance) return null
        val quadArea = polygonArea(points)
        if (quadArea <= 0.0 || contourArea / quadArea < minFill) return null
        return quadArea * (1.0 - ratioError)
    }

    /**
     * Limiares do Canny a partir da mediana da luminosidade (fundo claro ou escuro, foto com pouca
     * luz): mesmas constantes medidas no protótipo `tools/device-eval/proto/crop_proto.py`.
     */
    fun cannyThresholds(median: Double): Pair<Double, Double> =
        max(CANNY_MIN_LOW, CANNY_LOW_FACTOR * median) to min(255.0, CANNY_HIGH_FACTOR * median) + CANNY_HIGH_OFFSET

    /** Mediana de um histograma de 256 tons. */
    fun histogramMedian(histogram: LongArray): Double {
        val total = histogram.sum()
        if (total <= 0L) return 0.0
        var acc = 0L
        for (i in histogram.indices) {
            acc += histogram[i]
            if (acc * 2 >= total) return i.toDouble()
        }
        return 255.0
    }

    const val ROBUST_MIN_AREA = 0.08
    const val ROBUST_MAX_AREA = 0.97
    const val ROBUST_RATIO_TOLERANCE = 0.12
    const val ROBUST_MIN_FILL = 0.85
    private const val CANNY_MIN_LOW = 10.0
    private const val CANNY_LOW_FACTOR = 0.33
    private const val CANNY_HIGH_FACTOR = 0.665
    private const val CANNY_HIGH_OFFSET = 40.0

    private fun polygonArea(points: List<QuadPoint>): Double {
        if (points.size < 3) return 0.0
        var acc = 0.0
        for (i in points.indices) {
            val next = (i + 1) % points.size
            acc += (points[i].x * points[next].y) - (points[next].x * points[i].y)
        }
        return abs(acc) / 2.0
    }

    private fun distance(a: QuadPoint, b: QuadPoint): Double {
        return sqrt((a.x - b.x).pow(2) + (a.y - b.y).pow(2))
    }
}
