package br.com.pokescan.inventory.feature.capture.overlay

import br.com.pokescan.inventory.feature.capture.model.OverlayFrame

class OverlayFrameCalculator(
    private val widthRatio: Float = 63f,
    private val heightRatio: Float = 88f,
    private val occupiedHeightFraction: Float = 0.78f,
) {
    fun calculate(
        screenWidthDp: Float,
        screenHeightDp: Float,
        insetTopDp: Float,
        insetBottomDp: Float,
    ): OverlayFrame {
        val safeHeight = (screenHeightDp - insetTopDp - insetBottomDp).coerceAtLeast(0f)
        val targetHeight = safeHeight * occupiedHeightFraction
        val ratio = widthRatio / heightRatio
        val byHeightWidth = targetHeight * ratio
        val maxWidth = screenWidthDp * 0.94f
        val width = minOf(byHeightWidth, maxWidth)
        val height = width / ratio
        val left = (screenWidthDp - width) / 2f
        val top = insetTopDp + (safeHeight - height) / 2f
        return OverlayFrame(
            leftDp = left,
            topDp = top,
            widthDp = width,
            heightDp = height,
        )
    }
}
