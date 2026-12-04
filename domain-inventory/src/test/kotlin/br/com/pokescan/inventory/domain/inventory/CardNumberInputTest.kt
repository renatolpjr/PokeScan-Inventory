package br.com.pokescan.inventory.domain.inventory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardNumberInputTest {

    @Test
    fun `separa numero e total digitados`() {
        assertThat(CardNumberInput.parse("036/103")).isEqualTo("036" to "103")
        assertThat(CardNumberInput.parse(" 36 / 103 ")).isEqualTo("36" to "103")
        assertThat(CardNumberInput.parse("36")).isEqualTo("36" to null)
        assertThat(CardNumberInput.parse("tg05/tg30")).isEqualTo("TG05" to "TG30")
        assertThat(CardNumberInput.parse("SWSH051")).isEqualTo("SWSH051" to null)
    }

    @Test
    fun `texto que nao e numero nao dispara busca`() {
        assertThat(CardNumberInput.isSearchable("")).isFalse()
        assertThat(CardNumberInput.isSearchable("abc")).isFalse()
        assertThat(CardNumberInput.isSearchable("036/")).isFalse()
        assertThat(CardNumberInput.isSearchable("036/1")).isTrue()
    }

    @Test
    fun `codigo do catalogo a partir do idioma do item`() {
        assertThat(CatalogLanguages.catalogCode("zh")).isEqualTo("zh-tw")
        assertThat(CatalogLanguages.catalogCode("PT")).isEqualTo("pt")
        assertThat(CatalogLanguages.catalogCode("ja")).isEqualTo("ja")
    }
}
