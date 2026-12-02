package br.com.pokescan.inventory.vision.embedding

import kotlin.math.sqrt

internal object EmbeddingMath {

    fun normalizeL2(input: FloatArray): FloatArray {
        var sum = 0.0
        input.forEach { value -> sum += (value * value) }
        val norm = sqrt(sum).toFloat().takeIf { it > 0f } ?: 1f
        return FloatArray(input.size) { idx -> input[idx] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        var an = 0f
        var bn = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            an += a[i] * a[i]
            bn += b[i] * b[i]
        }
        if (an <= 0f || bn <= 0f) return 0f
        return (dot / (sqrt(an.toDouble()) * sqrt(bn.toDouble()))).toFloat().coerceIn(-1f, 1f)
    }
}
