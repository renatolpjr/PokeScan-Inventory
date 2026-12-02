package br.com.pokescan.inventory.vision.opencv

import kotlin.math.abs
import kotlin.math.max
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
