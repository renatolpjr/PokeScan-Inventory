package br.com.pokescan.inventory.feature.capture.camera

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardPresenceDetectorTest {

    private val detector = CardPresenceDetector()

    private fun frame(fill: (x: Int, y: Int) -> Int) =
        LumaFrame(48, 64, IntArray(48 * 64) { i -> fill(i % 48, i / 48).coerceIn(0, 255) })

    /** "Carta": blocos claros/escuros (texto, arte, bordas). */
    private fun card(seed: Int = 0) = frame { x, y -> if (((x + seed) / 3 + y / 4) % 2 == 0) 200 else 60 }

    @Test
    fun `camera tampada ou escura nao e carta`() {
        assertThat(detector.analyze(frame { _, _ -> 8 }).cardPresent).isFalse()
    }

    @Test
    fun `superficie lisa nao e carta`() {
        assertThat(detector.analyze(frame { _, _ -> 140 }).cardPresent).isFalse()
    }

    @Test
    fun `regiao com textura e contraste e carta`() {
        assertThat(detector.analyze(card()).cardPresent).isTrue()
    }

    @Test
    fun `disparo so apos carta parada e uma unica vez por carta`() {
        val gate = BurstCaptureGate(stableFramesRequired = 3, minIntervalMs = 0)
        val present = detector.analyze(card())
        var now = 0L
        val shots = (1..20).count { gate.onFrame(present, now++) }
        assertThat(shots).isEqualTo(1)
    }

    @Test
    fun `rearma quando a carta sai da moldura`() {
        val gate = BurstCaptureGate(stableFramesRequired = 3, minIntervalMs = 0)
        val present = detector.analyze(card())
        val empty = detector.analyze(frame { _, _ -> 140 })
        var now = 0L
        repeat(10) { gate.onFrame(present, now++) }
        repeat(3) { gate.onFrame(empty, now++) }
        val shots = (1..10).count { gate.onFrame(present, now++) }
        assertThat(shots).isEqualTo(1)
    }

    @Test
    fun `nunca dispara com a camera tampada`() {
        val gate = BurstCaptureGate(stableFramesRequired = 2, minIntervalMs = 0)
        val dark = detector.analyze(frame { _, _ -> 5 })
        assertThat((1..30).count { gate.onFrame(dark, it.toLong()) }).isEqualTo(0)
    }
}
