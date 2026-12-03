package br.com.pokescan.inventory.vision.embedding

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MediaPipeVisualEmbedderTest {

    @Test
    fun `usa cache por hash e evita reprocessar bytes iguais`() = runTest {
        val fakeEngine = RecordingEngine(result = floatArrayOf(1f, 0f, 0f))
        val embedder = MediaPipeVisualEmbedder(engine = fakeEngine)

        val input = byteArrayOf(1, 2, 3, 4)
        val first = embedder.embed(input)
        val second = embedder.embed(input)

        assertThat(fakeEngine.calls).isEqualTo(1)
        assertThat(first.toList()).isEqualTo(second.toList())
    }

    @Test
    fun `degrada para stub quando modelo nao carrega`() = runTest {
        val fakeEngine = RecordingEngine(result = null)
        val embedder = MediaPipeVisualEmbedder(engine = fakeEngine)

        val output = embedder.embed(byteArrayOf(10, 20, 30))

        assertThat(fakeEngine.calls).isEqualTo(1)
        assertThat(output.size).isEqualTo(32)
        val norm = kotlin.math.sqrt(output.sumOf { (it * it).toDouble() })
        assertThat(norm).isWithin(1e-5).of(1.0)
    }

    private class RecordingEngine(
        private val result: FloatArray?,
    ) : ByteArrayEmbeddingEngine {
        var calls = 0

        override fun isAvailable(): Boolean = result != null

        override fun embed(imageBytes: ByteArray): FloatArray? {
            calls += 1
            return result
        }
    }
}
