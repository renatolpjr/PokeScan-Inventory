package br.com.pokescan.inventory.domain.inventory.naming

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class LatinNameResolverTest {

    private val data: LatinNameData by lazy {
        File(ASSET).useLines { LatinNameData.parse(it) }
    }
    private val resolver by lazy { LatinNameResolver(data) }

    private fun latin(name: String) = resolver.resolve(name)

    @Test
    fun `nome ja latino nao muda`() {
        assertThat(latin("Charizard ex")).isNull()
        assertThat(latin("Eevee ex")).isNull()
        assertThat(resolver.latinOrSelf("Liepard")).isEqualTo("Liepard")
    }

    @Test
    fun `pokemon japones e chines viram o nome em ingles com o sufixo`() {
        assertThat(latin("リザードンex")).isEqualTo(LatinName("Charizard ex", LatinNameSource.POKEMON))
        assertThat(latin("ピカチュウ")?.value).isEqualTo("Pikachu")
        assertThat(latin("噴火龍ex")?.value).isEqualTo("Charizard ex")
        assertThat(latin("ゲッコウガVMAX")?.value).isEqualTo("Greninja VMAX")
        assertThat(latin("ｐｉｋａ")).isNull()
        assertThat(latin("ポリゴン2")?.value).isEqualTo("Porygon2")
    }

    @Test
    fun `formas, variacoes regionais e donos`() {
        assertThat(latin("メガリザードンXex")?.value).isEqualTo("Mega Charizard X ex")
        assertThat(latin("ヒスイ ゾロアークVSTAR")?.value).isEqualTo("Hisuian Zoroark VSTAR")
        assertThat(latin("かがやくゲッコウガ")?.value).isEqualTo("Radiant Greninja")
        assertThat(latin("ロケット団のミュウツーex")?.value).isEqualTo("Team Rocket's Mewtwo ex")
        assertThat(latin("ナンジャモのハラバリーex")?.value).isEqualTo("Iono's Bellibolt ex")
        assertThat(latin("火箭隊的超夢ex")?.value).isEqualTo("Team Rocket's Mewtwo ex")
        assertThat(latin("ピカチュウ&ゼクロムGX")?.value).isEqualTo("Pikachu & Zekrom GX")
        assertThat(latin("オーガポン いしずえのめんex")?.value).isEqualTo("Cornerstone Mask Ogerpon ex")
        assertThat(latin("月月熊 赫月ex")?.value).isEqualTo("Bloodmoon Ursaluna ex")
        // "ブラッキー" (Umbreon) não é "ブラック" + "キー".
        assertThat(latin("ブラッキーVMAX")?.value).isEqualTo("Umbreon VMAX")
    }

    @Test
    fun `energias e itens`() {
        assertThat(latin("基本炎エネルギー")).isEqualTo(LatinName("Basic Fire Energy", LatinNameSource.ENERGIA))
        assertThat(latin("基本超能量")?.value).isEqualTo("Basic Psychic Energy")
        assertThat(latin("ふしぎなアメ")).isEqualTo(LatinName("Rare Candy", LatinNameSource.DICIONARIO))
    }

    @Test
    fun `treinador sem nome em ingles usa a mesma carta no TCG indonesio`() {
        assertThat(latin("エリカの招待")).isEqualTo(LatinName("Undangan Erika", LatinNameSource.TCG_INDONESIO))
    }

    @Test
    fun `sem dicionario, kana vira romaji e nunca sobra kana`() {
        val vazio = LatinNameResolver(LatinNameData.EMPTY)
        assertThat(vazio.resolve("ナンジャモ")).isEqualTo(LatinName("Nanjamo", LatinNameSource.ROMANIZACAO))
        assertThat(vazio.resolve("ネストボール")?.value).isEqualTo("Nesutobooru")
        assertThat(vazio.resolve("ポケモンいれかえ")?.value).isEqualTo("Pokemonirekae")
        val comHan = LatinNameResolver(LatinNameData.EMPTY, han = { it.replace("博士", " hakase ") })
        assertThat(comHan.resolve("博士の研究")?.value).isEqualTo("Hakase No研究")
    }

    /**
     * Pokémon de coleções que também saíram na Indonésia (onde o nome impresso é o inglês):
     * mede o acerto do resolvedor sobre os pares gerados pelo script (`tools/latin-names`).
     */
    @Test
    fun `acerta pelo menos 98 por cento dos pokemon da validacao`() {
        val rows = File(VALIDATION).readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }
        val erros = rows.filter { (_, nome, esperado) -> !same(latin(nome)?.value, esperado) }
        val acerto = 1.0 - erros.size.toDouble() / rows.size
        println("validação: ${rows.size - erros.size}/${rows.size} (${"%.1f".format(acerto * 100)}%)")
        erros.take(40).forEach { (lang, nome, esperado) -> println("  $lang $nome → ${latin(nome)?.value} (esperado $esperado)") }
        assertThat(rows.size).isAtLeast(300)
        assertThat(acerto).isAtLeast(0.98)
    }

    /** "Charizard GX" = "Charizard-GX"; maiúsculas e espaços não contam. */
    private fun same(a: String?, b: String): Boolean {
        fun n(s: String) = s.lowercase().replace("-", " ").replace("’", "'").split(' ').filter { it.isNotEmpty() }
        return a != null && n(a) == n(b)
    }

    private companion object {
        const val ASSET = "../data/data-recognition/src/main/assets/latin_names.tsv"
        const val VALIDATION = "src/test/resources/latin_names_validation.tsv"
    }
}
