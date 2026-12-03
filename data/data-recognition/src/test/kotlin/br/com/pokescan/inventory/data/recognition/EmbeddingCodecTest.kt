package br.com.pokescan.inventory.data.recognition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EmbeddingCodecTest {

    @Test
    fun `encode e decode preservam o vetor`() {
        val original = floatArrayOf(0.1f, -0.5f, 1f, 0f, 3.25f)
        val decoded = RoomCandidateEmbeddingCache.decode(RoomCandidateEmbeddingCache.encode(original))
        assertThat(decoded.toList()).isEqualTo(original.toList())
    }
}
