package br.com.pokescan.inventory.data.catalog

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PrintedCodeResolverTest {
    private val resolver = PrintedCodeResolver()

    @Test
    fun `resolve codigos oficiais`() {
        assertThat(resolver.resolve("SVI")).isEqualTo("sv01")
        assertThat(resolver.resolve("PAL")).isEqualTo("sv02")
        assertThat(resolver.resolve("OBF")).isEqualTo("sv03")
        assertThat(resolver.resolve("MEW")).isEqualTo("sv03.5")
        assertThat(resolver.resolve("SVP")).isEqualTo("svp")
        assertThat(resolver.resolve("PAR")).isEqualTo("sv04")
        assertThat(resolver.resolve("PAF")).isEqualTo("sv04.5")
        assertThat(resolver.resolve("TEF")).isEqualTo("sv05")
        assertThat(resolver.resolve("TWM")).isEqualTo("sv06")
        assertThat(resolver.resolve("SFA")).isEqualTo("sv06.5")
        assertThat(resolver.resolve("SCR")).isEqualTo("sv07")
        assertThat(resolver.resolve("SSP")).isEqualTo("sv08")
        assertThat(resolver.resolve("PRE")).isEqualTo("sv08.5")
        assertThat(resolver.resolve("JTG")).isEqualTo("sv09")
        assertThat(resolver.resolve("DRI")).isEqualTo("sv10")
    }

    @Test
    fun `normaliza ruído de ocr`() {
        assertThat(resolver.resolve(" s v i ")).isEqualTo("sv01")
        assertThat(resolver.resolve("5vp")).isEqualTo("svp")
        assertThat(resolver.resolve("sv1")).isEqualTo("sv01")
        assertThat(resolver.resolve("0bf")).isEqualTo("sv03")
    }

    @Test
    fun `retorna null quando nao resolve`() {
        assertThat(resolver.resolve("XYZ")).isNull()
        assertThat(resolver.resolve("")) .isNull()
        assertThat(resolver.resolve(null)).isNull()
    }
}
