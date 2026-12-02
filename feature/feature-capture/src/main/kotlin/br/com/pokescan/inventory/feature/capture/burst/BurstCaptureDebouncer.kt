package br.com.pokescan.inventory.feature.capture.burst

class BurstCaptureDebouncer(
    private val minIntervalMs: Long = 1200L,
) {
    private var lastCaptureAtMs: Long = Long.MIN_VALUE

    fun shouldCapture(nowMs: Long, isStable: Boolean): Boolean {
        if (!isStable) return false
        if (lastCaptureAtMs == Long.MIN_VALUE || nowMs - lastCaptureAtMs >= minIntervalMs) {
            lastCaptureAtMs = nowMs
            return true
        }
        return false
    }

    fun reset() {
        lastCaptureAtMs = Long.MIN_VALUE
    }
}
