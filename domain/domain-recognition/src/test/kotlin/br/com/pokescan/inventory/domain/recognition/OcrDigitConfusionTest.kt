package br.com.pokescan.inventory.domain.recognition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OcrDigitConfusionTest {

    @Test
    fun `vizinhos do total trocam um digito parecido`() {
        val vizinhos = OcrDigitConfusion.neighbours(70)
        assertThat(vizinhos).containsAtLeast(71, 78, 10)
        assertThat(vizinhos).doesNotContain(70)
        assertThat(vizinhos).doesNotContain(72)
        assertThat(OcrDigitConfusion.neighbours(0)).isEmpty()
    }

    @Test
    fun `total lido e compativel com o impresso so por um digito parecido`() {
        assertThat(OcrDigitConfusion.compatible(70, 71)).isTrue()
        assertThat(OcrDigitConfusion.compatible(71, 70)).isTrue()
        assertThat(OcrDigitConfusion.compatible(86, 86)).isTrue()
        assertThat(OcrDigitConfusion.compatible(88, 86)).isTrue()
        assertThat(OcrDigitConfusion.compatible(103, 141)).isFalse()
        assertThat(OcrDigitConfusion.compatible(70, 72)).isFalse()
        // Dois dígitos trocados já é outra coleção.
        assertThat(OcrDigitConfusion.compatible(70, 11)).isFalse()
    }

    @Test
    fun `numero da carta com o 1 inicial lido como 0`() {
        // Caso real: PCG4 117/106 (secreta) lido 017/106.
        assertThat(OcrDigitConfusion.numberNeighbours("017")).contains("117")
        assertThat(OcrDigitConfusion.numberNeighbours("TG05")).isEmpty()
        assertThat(OcrDigitConfusion.similarNumber("017", "117")).isTrue()
        assertThat(OcrDigitConfusion.similarNumber("017", "17")).isFalse()
        assertThat(OcrDigitConfusion.similarNumber("017", "217")).isFalse()
    }
}
