package br.com.pokescan.inventory.domain.inventory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CatalogSourcesTest {

    @Test
    fun `ids da PokeWallet tem prefixo proprio`() {
        assertThat(CatalogSources.pokeWalletId("-38")).isEqualTo("pw--38")
        assertThat(CatalogSources.isPokeWallet("pw-abc")).isTrue()
        assertThat(CatalogSources.isPokeWallet("me04-041")).isFalse()
        assertThat(CatalogSources.externalId("pw-abc")).isEqualTo("abc")
        assertThat(CatalogSources.externalId("me04")).isNull()
        assertThat(CatalogSources.sourceOf("pw--38")).isEqualTo(CatalogSource.POKEWALLET)
    }

    @Test
    fun `imagem em baixa resolucao de cada fonte`() {
        assertThat(CatalogSources.lowResImage("https://assets.tcgdex.net/pt/me/me04/041"))
            .isEqualTo("https://assets.tcgdex.net/pt/me/me04/041/low.webp")
        assertThat(CatalogSources.lowResImage(CatalogSources.pokeWalletImageBase("b9f8")))
            .isEqualTo("https://api.pokewallet.io/images/b9f8?size=low")
        assertThat(CatalogSources.lowResImage(null)).isNull()
    }

    @Test
    fun `idiomas que a PokeWallet oferece`() {
        assertThat(CatalogSources.pokeWalletLanguages("zh-tw")).containsExactly("chn", "che")
        assertThat(CatalogSources.supportsPokeWallet("pt")).isFalse()
        assertThat(CatalogSources.supportsPokeWallet("ja")).isTrue()
        assertThat(CatalogSource.fromName("xyz")).isEqualTo(CatalogSource.TCGDEX)
    }
}
