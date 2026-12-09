package br.com.pokescan.inventory.domain.inventory.naming

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Nome da coleção sempre em letras latinas (como o nome da carta). */
class SetNamesTest {

    private val resolver = LatinNameResolver(LatinNameData.EMPTY)

    @Test
    fun `colecao japonesa usa o nome em ingles pelo id`() {
        assertThat(SetNames.latin("SV5M", "サイバージャッジ", resolver)).isEqualTo("Cyber Judge")
        assertThat(SetNames.latin("SV2P", "スノーハザード", resolver)).isEqualTo("Snow Hazard")
        assertThat(SetNames.latin("S12a", "VSTARユニバース", resolver)).isEqualTo("VSTAR Universe")
        // Id em outra caixa (sigla lida do rodapé).
        assertThat(SetNames.latin("sv5m", "サイバージャッジ", resolver)).isEqualTo("Cyber Judge")
    }

    @Test
    fun `colecao chinesa com o mesmo id da japonesa`() {
        assertThat(SetNames.latin("S9", "星星誕生", resolver)).isEqualTo("Star Birth")
    }

    @Test
    fun `sem id acha pelo nome japones`() {
        assertThat(SetNames.latin(null, "サイバージャッジ", resolver)).isEqualTo("Cyber Judge")
    }

    @Test
    fun `nome ja em letras nao muda`() {
        assertThat(SetNames.latin("sv05", "Temporal Forces", resolver)).isEqualTo("Temporal Forces")
        assertThat(SetNames.latin("SV5M", "Cyber Judge", resolver)).isEqualTo("Cyber Judge")
        assertThat(SetNames.latin("SV5M", null, resolver)).isNull()
    }

    @Test
    fun `colecao desconhecida e romanizada`() {
        val latin = SetNames.latin("PMCG2", "ポケモンジャングル", resolver)!!
        assertThat(LatinScript.needsLatin(latin)).isFalse()
    }

    @Test
    fun `busca pelo nome em ingles para o autocomplete`() {
        assertThat(SetNames.idsMatching("cyber")).containsExactly("SV5M")
        assertThat(SetNames.idsMatching("cy")).isEmpty()
    }
}
