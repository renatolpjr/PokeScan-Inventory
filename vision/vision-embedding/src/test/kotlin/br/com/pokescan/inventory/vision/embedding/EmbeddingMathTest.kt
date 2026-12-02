package br.com.pokescan.inventory.vision.embedding

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EmbeddingMathTest {

    @Test
    fun `normalizacao l2 produz norma 1`() {
        val normalized = EmbeddingMath.normalizeL2(floatArrayOf(3f, 4f))
        val norm = kotlin.math.sqrt(normalized.sumOf { (it * it).toDouble() })
        assertThat(norm).isWithin(1e-5).of(1.0)
    }

    @Test
    fun `similaridade de cosseno retorna 1 para vetores identicos`() {
        val sim = EmbeddingMath.cosineSimilarity(floatArrayOf(1f, 2f), floatArrayOf(1f, 2f))
        assertThat(sim).isWithin(1e-5f).of(1f)
    }

    @Test
    fun `similaridade de cosseno retorna 0 para vetores ortogonais`() {
        val sim = EmbeddingMath.cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f))
        assertThat(sim).isWithin(1e-5f).of(0f)
    }
}
