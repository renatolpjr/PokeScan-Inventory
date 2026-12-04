package br.com.pokescan.inventory.domain.inventory.carddata

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardKeyNormalizerTest {

    @Test
    fun `numero sem total e sem zeros a esquerda`() {
        assertThat(CardKeyNormalizer.number("041/086")).isEqualTo("41")
        assertThat(CardKeyNormalizer.number("041")).isEqualTo("41")
        assertThat(CardKeyNormalizer.number("41")).isEqualTo("41")
        assertThat(CardKeyNormalizer.number("TG05")).isEqualTo("TG5")
        assertThat(CardKeyNormalizer.number("swsh001")).isEqualTo("SWSH1")
        assertThat(CardKeyNormalizer.number("000")).isEqualTo("0")
        assertThat(CardKeyNormalizer.number("")).isNull()
    }

    @Test
    fun `sigla em maiusculas e so letras e digitos`() {
        assertThat(CardKeyNormalizer.setCode("cri")).isEqualTo("CRI")
        assertThat(CardKeyNormalizer.setCode(" SV3pt5 ")).isEqualTo("SV3PT5")
        assertThat(CardKeyNormalizer.setCode("")).isNull()
    }

    @Test
    fun `total impresso`() {
        assertThat(CardKeyNormalizer.printedTotal("041/086")).isEqualTo(86)
        assertThat(CardKeyNormalizer.printedTotal("106")).isNull()
    }

    @Test
    fun `mesma carta com formatos diferentes de numero`() {
        val key = CardLookupKey(setCode = "CRI", number = "041", printedTotal = 86, name = "Gourgeist ex")
        assertThat(key.normalized).isEqualTo("CRI-41")
        assertThat(CardKeyNormalizer.matches(key, "CRI", "041/086", 86, "Gourgeist ex")).isTrue()
        assertThat(CardKeyNormalizer.matches(key, "cri", "41", null, null)).isTrue()
    }

    @Test
    fun `sigla ou total diferentes nao batem`() {
        val key = CardLookupKey(setCode = "CRI", number = "041", printedTotal = 86, name = "Gourgeist ex")
        // Mesmo número em outra coleção (achado real na busca "CRI 041": SV5a 041/066).
        assertThat(CardKeyNormalizer.matches(key, "SV5a", "041/066", 66, "Hisuian Growlithe")).isFalse()
        assertThat(CardKeyNormalizer.matches(key, "CRI", "042/086", 86, "Gourgeist ex")).isFalse()
        assertThat(CardKeyNormalizer.matches(key, "CRI", "041/083", 83, "Gourgeist ex")).isFalse()
    }

    @Test
    fun `sigla numerica da outra API cai para total e nome`() {
        val key = CardLookupKey(setCode = "CRI", number = "041", printedTotal = 86, name = "Gourgeist ex")
        assertThat(CardKeyNormalizer.matches(key, "24655", "041/086", 86, "Gourgeist ex")).isTrue()
        assertThat(CardKeyNormalizer.matches(key, "24653", "041/083", 83, "Gourgeist ex")).isFalse()
    }

    @Test
    fun `sem sigla nem total decide pelo nome`() {
        val key = CardLookupKey(setCode = null, number = "5", printedTotal = null, name = "Pokémon Tropius")
        assertThat(CardKeyNormalizer.matches(key, null, "005", null, "Pokemon Tropius")).isTrue()
        assertThat(CardKeyNormalizer.matches(key, null, "005", null, "Pikachu")).isFalse()
    }

    @Test
    fun `consulta de busca`() {
        assertThat(CardKeyNormalizer.searchQuery(CardLookupKey("cri", "041", 86, "Gourgeist ex"))).isEqualTo("CRI 041")
        assertThat(CardKeyNormalizer.searchQuery(CardLookupKey(null, "041", null, "Gourgeist ex"))).isEqualTo("Gourgeist ex 041")
        assertThat(CardKeyNormalizer.searchQuery(CardLookupKey(null, "041", null, null))).isNull()
    }
}
