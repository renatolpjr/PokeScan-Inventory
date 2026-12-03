package br.com.pokescan.inventory.vision.opencv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InSampleSizeTest {

    @Test
    fun `foto de 12MP e reduzida mantendo o maior lado acima do alvo`() {
        val sample = OpenCvCardPreprocessor.calculateInSampleSize(4000, 3000, 1600)
        assertThat(sample).isEqualTo(2)
        assertThat(4000 / sample).isAtLeast(1600)
    }

    @Test
    fun `foto de 50MP usa amostragem maior`() {
        assertThat(OpenCvCardPreprocessor.calculateInSampleSize(8192, 6144, 1600)).isEqualTo(4)
    }

    @Test
    fun `imagem pequena nao e reduzida`() {
        assertThat(OpenCvCardPreprocessor.calculateInSampleSize(800, 600, 1600)).isEqualTo(1)
    }
}
