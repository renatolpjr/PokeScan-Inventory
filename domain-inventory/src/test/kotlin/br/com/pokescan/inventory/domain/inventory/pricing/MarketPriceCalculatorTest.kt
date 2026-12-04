package br.com.pokescan.inventory.domain.inventory.pricing

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarketPriceCalculatorTest {

    /** Gourgeist ex CRI 041/086 como a API devolveu em 04/12/2026. */
    private val gourgeist = MypProduct(
        internalCode = 325021,
        cardCode = "pokemon_cri_041/086",
        editionCode = "CRI",
        minPrice = 0.45,
        avgPrice = 5.68,
        prices = listOf(
            MypPrintingPrice("English", "Normal", 2.90),
            MypPrintingPrice("Japanese", "Normal", 4.00),
            MypPrintingPrice("Portuguese", "Normal", 0.49),
            MypPrintingPrice("English", "Foil", 3.00),
            MypPrintingPrice("Italian", "Foil", 5.00),
            MypPrintingPrice("Portuguese", "Foil", 1.00),
            MypPrintingPrice("Japanese", "Full-Art", 10.00),
            MypPrintingPrice("Portuguese", "Full-Art", 10.00),
        ),
        link = null,
    )

    @Test
    fun `portugues usa minimo e medio do MYP e o maior preco por impressao`() {
        val range = MarketPriceCalculator.rangeFor(gourgeist, "pt")
        assertThat(range).isEqualTo(MarketPriceRange(0.45, 5.68, 10.0))
    }

    @Test
    fun `maximo nunca fica abaixo do medio`() {
        val product = gourgeist.copy(avgPrice = 11.0, prices = listOf(MypPrintingPrice("English", "Normal", 7.0)))
        assertThat(MarketPriceCalculator.rangeFor(product, "en").max).isEqualTo(11.0)
    }

    @Test
    fun `japones usa so as ofertas em japones`() {
        val range = MarketPriceCalculator.rangeFor(gourgeist, "ja")
        assertThat(range).isEqualTo(MarketPriceRange(4.0, 7.0, 10.0))
    }

    @Test
    fun `idioma sem oferta fica vazio`() {
        assertThat(MarketPriceCalculator.rangeFor(gourgeist, "zh").isEmpty).isTrue()
    }

    @Test
    fun `converte texto da API`() {
        assertThat(MarketPriceCalculator.parsePrice("15.00")).isEqualTo(15.0)
        assertThat(MarketPriceCalculator.parsePrice(null)).isNull()
        assertThat(MarketPriceCalculator.parsePrice("")).isNull()
    }
}
