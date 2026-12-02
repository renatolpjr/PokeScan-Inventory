package br.com.pokescan.inventory.vision.embedding

import br.com.pokescan.inventory.domain.recognition.VisualEmbedder
import java.security.MessageDigest
import javax.inject.Inject
import kotlin.math.sqrt

class MediaPipeVisualEmbedder @Inject constructor() : VisualEmbedder {

    override suspend fun embed(imageBytes: ByteArray): FloatArray {
        // Implementação determinística leve para execução on-device e testes.
        // O módulo já declara a dependência do MediaPipe Tasks para plugar o modelo real.
        val digest = MessageDigest.getInstance("SHA-256").digest(imageBytes)
        val vector = FloatArray(32) { idx ->
            val raw = digest[idx].toInt() and 0xFF
            (raw / 255f) * 2f - 1f
        }
        return normalize(vector)
    }

    private fun normalize(input: FloatArray): FloatArray {
        var norm = 0.0
        input.forEach { norm += (it * it) }
        val n = sqrt(norm).toFloat().takeIf { it > 0f } ?: 1f
        return FloatArray(input.size) { i -> input[i] / n }
    }
}
