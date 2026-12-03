package br.com.pokescan.inventory.feature.capture.camera

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Quadro reduzido de luminância (0..255), linha a linha, vindo do ImageAnalysis.
 * Pequeno de propósito (~48×64) para a análise custar microssegundos por quadro.
 */
class LumaFrame(val width: Int, val height: Int, val values: IntArray) {
    operator fun get(x: Int, y: Int): Int = values[y * width + x]
}

data class FramePresence(
    val cardPresent: Boolean,
    val mean: Double,
    val contrast: Double,
    val edgeEnergy: Double,
    /** Assinatura 6×6 da região central, para saber se a carta mudou. */
    val signature: DoubleArray,
)

/**
 * Heurística leve de "há uma carta na moldura": a região central não pode estar escura nem
 * estourada, e precisa ter contraste e bordas (texto, arte e borda da carta). Uma mesa lisa,
 * a câmera tampada ou o teto não passam.
 */
class CardPresenceDetector(
    private val minMean: Double = 40.0,
    private val maxMean: Double = 235.0,
    private val minContrast: Double = 22.0,
    private val minEdgeEnergy: Double = 7.0,
) {
    fun analyze(frame: LumaFrame): FramePresence {
        val x0 = (frame.width * REGION_START).toInt()
        val x1 = (frame.width * REGION_END).toInt()
        val y0 = (frame.height * REGION_START).toInt()
        val y1 = (frame.height * REGION_END).toInt()

        var sum = 0.0
        var sumSq = 0.0
        var edges = 0.0
        var count = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val v = frame[x, y].toDouble()
                sum += v
                sumSq += v * v
                if (x + 1 < x1) edges += abs(frame[x + 1, y] - frame[x, y])
                if (y + 1 < y1) edges += abs(frame[x, y + 1] - frame[x, y])
                count++
            }
        }
        if (count == 0) return FramePresence(false, 0.0, 0.0, 0.0, DoubleArray(0))
        val mean = sum / count
        val contrast = sqrt((sumSq / count - mean * mean).coerceAtLeast(0.0))
        val edgeEnergy = edges / count

        val present = mean in minMean..maxMean && contrast >= minContrast && edgeEnergy >= minEdgeEnergy
        return FramePresence(present, mean, contrast, edgeEnergy, signature(frame, x0, x1, y0, y1))
    }

    private fun signature(frame: LumaFrame, x0: Int, x1: Int, y0: Int, y1: Int): DoubleArray {
        val cells = DoubleArray(GRID * GRID)
        val counts = IntArray(GRID * GRID)
        for (y in y0 until y1) {
            val gy = ((y - y0) * GRID / (y1 - y0)).coerceAtMost(GRID - 1)
            for (x in x0 until x1) {
                val gx = ((x - x0) * GRID / (x1 - x0)).coerceAtMost(GRID - 1)
                cells[gy * GRID + gx] += frame[x, y].toDouble()
                counts[gy * GRID + gx]++
            }
        }
        return DoubleArray(cells.size) { i -> if (counts[i] == 0) 0.0 else cells[i] / counts[i] }
    }

    companion object {
        /** Região central analisada (a moldura de 63:88 fica no meio da tela). */
        const val REGION_START = 0.2f
        const val REGION_END = 0.8f
        private const val GRID = 6

        /** Diferença média entre assinaturas (0..255). */
        fun signatureDistance(a: DoubleArray, b: DoubleArray): Double {
            if (a.isEmpty() || a.size != b.size) return Double.MAX_VALUE
            var total = 0.0
            for (i in a.indices) total += abs(a[i] - b[i])
            return total / a.size
        }
    }
}

/**
 * Decide quando o disparo contínuo tira a foto:
 * - a carta precisa estar presente e parada por [stableFramesRequired] quadros seguidos;
 * - depois de uma foto, só rearma quando a carta sai da moldura ou é trocada por outra
 *   (assinatura bem diferente) — evita várias fotos da mesma carta;
 * - respeita um intervalo mínimo entre fotos.
 */
class BurstCaptureGate(
    private val stableFramesRequired: Int = 6,
    private val stillThreshold: Double = 6.0,
    private val changedThreshold: Double = 28.0,
    private val minIntervalMs: Long = 1_200L,
) {
    private var armed = true
    private var stableFrames = 0
    private var previous: DoubleArray? = null
    private var lastCaptured: DoubleArray? = null
    private var lastCaptureAt = Long.MIN_VALUE

    fun onFrame(presence: FramePresence, nowMs: Long): Boolean {
        val prev = previous
        previous = presence.signature

        if (!presence.cardPresent) {
            stableFrames = 0
            armed = true // carta saiu da moldura: a próxima pode ser fotografada
            return false
        }
        val captured = lastCaptured
        if (!armed && captured != null &&
            CardPresenceDetector.signatureDistance(captured, presence.signature) > changedThreshold
        ) {
            armed = true // trocou de carta sem esvaziar a moldura
        }

        val still = prev != null && CardPresenceDetector.signatureDistance(prev, presence.signature) <= stillThreshold
        stableFrames = if (still) stableFrames + 1 else 0

        val intervalOk = lastCaptureAt == Long.MIN_VALUE || nowMs - lastCaptureAt >= minIntervalMs
        if (armed && stableFrames >= stableFramesRequired && intervalOk) {
            armed = false
            stableFrames = 0
            lastCaptured = presence.signature
            lastCaptureAt = nowMs
            return true
        }
        return false
    }

    fun reset() {
        armed = true
        stableFrames = 0
        previous = null
        lastCaptured = null
        lastCaptureAt = Long.MIN_VALUE
    }
}
