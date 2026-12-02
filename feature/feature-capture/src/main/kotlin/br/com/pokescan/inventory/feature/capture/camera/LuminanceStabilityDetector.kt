package br.com.pokescan.inventory.feature.capture.camera

import kotlin.math.abs

class LuminanceStabilityDetector(
    private val maxHistory: Int = 8,
    private val meanDeltaThreshold: Double = 2.0,
) {
    private val history = ArrayDeque<Double>()

    fun update(luminance: Double): Boolean {
        history.addLast(luminance)
        while (history.size > maxHistory) {
            history.removeFirst()
        }
        if (history.size < maxHistory) return false
        val deltas = history.zipWithNext { a, b -> abs(a - b) }
        val meanDelta = deltas.average()
        return meanDelta <= meanDeltaThreshold
    }

    fun reset() {
        history.clear()
    }
}
