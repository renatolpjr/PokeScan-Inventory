package br.com.pokescan.inventory.data.inventory.work

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PrintedNumbersTest {

    @Test
    fun `mesmo numero com ou sem zeros`() {
        assertThat(sameNumber("36", "036")).isTrue()
        assertThat(sameNumber("036/103", "36")).isTrue()
        assertThat(sameNumber("TG05", "TG5")).isTrue()
        assertThat(sameNumber("36", "37")).isFalse()
        assertThat(sameNumber(null, "36")).isFalse()
    }

    @Test
    fun `numero completo vem do rodape quando o catalogo nao tem o total`() {
        assertThat(printedFullNumber("246", "246", "208")).isEqualTo("246/208")
        assertThat(printedFullNumber("36", "036", "103")).isEqualTo("036/103")
        // Catálogo já completo ganha; rodape de outra carta é ignorado.
        assertThat(printedFullNumber("041/086", "041", "086")).isEqualTo("041/086")
        assertThat(printedFullNumber("36", "37", "103")).isEqualTo("36")
        assertThat(printedFullNumber("36", "036", null)).isEqualTo("36")
    }
}
