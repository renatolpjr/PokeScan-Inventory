package br.com.pokescan.inventory.domain.inventory.naming

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LatinSetNamesTest {

    private val resolver = LatinNameResolver(LatinNameData.EMPTY)

    @Test
    fun `colecao japonesa vira o nome em ingles pelo id`() {
        assertThat(LatinSetNames.of("SV6", "変幻の仮面", resolver)).isEqualTo("Mask of Change")
        assertThat(LatinSetNames.of("S12a", "VSTARユニバース", resolver)).isEqualTo("VSTAR Universe")
        assertThat(LatinSetNames.of("M2a", "MEGAドリームex", resolver)).isEqualTo("MEGA Dream ex")
        // zh-tw usa os mesmos ids da TCGdex.
        assertThat(LatinSetNames.of("SV6", "變幻假面", resolver)).isEqualTo("Mask of Change")
    }

    @Test
    fun `nome ja latino fica como esta`() {
        assertThat(LatinSetNames.of("sv06", "Twilight Masquerade", resolver)).isEqualTo("Twilight Masquerade")
        assertThat(LatinSetNames.of("pw--243", "Terastal Gathering", resolver)).isEqualTo("Terastal Gathering")
    }

    @Test
    fun `colecao fora do dicionario vira romanizacao com o id`() {
        val name = LatinSetNames.of("XX9", "ナイトワンダラー", resolver)
        assertThat(LatinScript.needsLatin(name)).isFalse()
        assertThat(name).endsWith("(XX9)")
    }

    @Test
    fun `dicionario cobre as colecoes japonesas recentes`() {
        listOf("SV1S", "SV2a", "SV4a", "SV8a", "SV10", "SV11B", "M1L", "M2", "M2a", "M3", "S8b", "S12a", "SM12a")
            .forEach { id -> assertThat(LatinSetNames.ENGLISH).containsKey(id) }
    }
}
