package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.lang.reflect.Proxy

/** Edição manual: coleção pelo nome/sigla e a carta pelo número, com a busca do reconhecimento. */
class RoomManualCardLookupTest {

    private val sets = listOf(
        set("me04", "pt", "Caos Ascendente", "CRI", printedTotal = 86, total = 90),
        set("sv10", "pt", "Rivais Predestinados", "DRI", printedTotal = 182, total = 244),
        set("pw--245", "zh-tw", "30th Celebration", "30THC", printedTotal = null, total = 165),
        set("pw--1", "zh-tw", "151C", "151C", printedTotal = null, total = 192),
        set("SV2P", "ja", "スノーハザード", null, printedTotal = 71, total = 99),
        set("SV5M", "ja", "サイバージャッジ", null, printedTotal = 71, total = 100),
    )
    private val cards = listOf(
        card("me04-041", "pt", "041", "Gourgeist ex", "me04", rarity = "Dupla Rara"),
        card("me04-042", "pt", "042", "Pumpkaboo", "me04"),
        // Duas impressões do mesmo número na mesma coleção.
        card("sv10-036", "pt", "036", "Pikachu", "sv10"),
        card("sv10-036-holo", "pt", "036", "Pikachu", "sv10"),
        card("pw-pikachu", "zh-tw", "36", "Pikachu", "pw--245"),
        card("pw-151-36", "zh-tw", "36", "Kakuna", "pw--1"),
        card("SV2P-079", "ja", "079", "ベラカス", "SV2P", rarity = "AR"),
        card("SV5M-079", "ja", "079", "ドリュウズ", "SV5M", rarity = "AR"),
    )

    private val dao = fakeDao()
    private val lookup = RoomManualCardLookup(dao, RoomCandidateCatalog(dao, PrintedCodeResolver(emptyMap())))

    @Test
    fun `colecao pesquisa a partir do terceiro caractere por nome ou sigla`() = runTest {
        assertThat(lookup.searchSets("ca", "pt")).isEmpty()
        assertThat(lookup.searchSets("caos", "pt").map { it.id }).containsExactly("me04")
        assertThat(lookup.searchSets("DRI", "pt").map { it.id }).containsExactly("sv10")
        val pokeWallet = lookup.searchSets("30th", "zh-tw").single()
        assertThat(pokeWallet.title).isEqualTo("30th Celebration · 30THC")
        assertThat(pokeWallet.origin).isEqualTo("zh-tw · PokéWallet")
    }

    @Test
    fun `colecao escolhida e numero curto preenchem com a numeracao completa`() = runTest {
        val carta = lookup.findCards("pt", "41", setId = "me04").single()
        assertThat(carta.tcgdexId).isEqualTo("me04-041")
        assertThat(carta.name).isEqualTo("Gourgeist ex")
        assertThat(carta.fullNumber).isEqualTo("041/086")
        assertThat(carta.setCode).isEqualTo("CRI")
        assertThat(carta.setName).isEqualTo("Caos Ascendente")
        assertThat(carta.rarity).isEqualTo("Dupla Rara")
    }

    @Test
    fun `duas impressoes do mesmo numero viram opcoes para escolher`() = runTest {
        val cartas = lookup.findCards("pt", "036/182", setText = "Rivais")
        assertThat(cartas.map { it.tcgdexId }).containsExactly("sv10-036", "sv10-036-holo")
        assertThat(cartas.map { it.fullNumber }.distinct()).containsExactly("036/182")
    }

    @Test
    fun `sem colecao usa a busca do reconhecimento por numero e total`() = runTest {
        val carta = lookup.findCards("pt", "041/086").single()
        assertThat(carta.tcgdexId).isEqualTo("me04-041")
    }

    @Test
    fun `chines pela PokeWallet mantem o total digitado quando a colecao nao tem total impresso`() = runTest {
        val carta = lookup.findCards("zh-tw", "036/103", setText = "30th").single()
        assertThat(carta.tcgdexId).isEqualTo("pw-pikachu")
        assertThat(carta.fullNumber).isEqualTo("036/103")

        // Sigla digitada (sem escolher na lista) também serve.
        assertThat(lookup.findCards("zh-tw", "36", setText = "30THC").single().fullNumber).isEqualTo("36")
    }

    @Test
    fun `colecao errada no campo ainda oferece as cartas de mesmo numero e total de outras colecoes`() = runTest {
        // Item reconhecido como Rabsca (Snow Hazard, SV2P 079/071); a carta é a Excadrill SV5M 079/071.
        val cartas = lookup.findCards("ja", "079/071", setText = "スノーハザード", name = "Rabsca")
        assertThat(cartas.map { it.tcgdexId }).containsExactly("SV2P-079", "SV5M-079").inOrder()
        assertThat(cartas.map { it.fullNumber }.distinct()).containsExactly("079/071")

        // Coleção escolhida na lista continua filtrando só por ela.
        assertThat(lookup.findCards("ja", "079/071", setId = "SV5M").map { it.tcgdexId }).containsExactly("SV5M-079")
    }

    @Test
    fun `numero que nao existe na colecao nao inventa carta`() = runTest {
        assertThat(lookup.findCards("pt", "999", setId = "me04")).isEmpty()
        assertThat(lookup.findCards("pt", "abc")).isEmpty()
    }

    @Test
    fun `numeracao completa`() {
        assertThat(RoomManualCardLookup.fullNumber("41", 86, "41", null)).isEqualTo("41/86")
        assertThat(RoomManualCardLookup.fullNumber("41", 86, "041", null)).isEqualTo("041/086")
        assertThat(RoomManualCardLookup.fullNumber("210", 198, "210", null)).isEqualTo("210/198")
        assertThat(RoomManualCardLookup.fullNumber("36", null, "036", "103")).isEqualTo("036/103")
        assertThat(RoomManualCardLookup.fullNumber("TG05", null, "TG05", "TG30")).isEqualTo("TG05/TG30")
        assertThat(RoomManualCardLookup.fullNumber("36", null, "36", null)).isEqualTo("36")
    }

    @Test
    fun `total digitado corrige o aprendido errado so na PokeWallet`() {
        // Coleção da PokéWallet aprendeu 70 de uma leitura "012/070"; o usuário digita 071.
        assertThat(RoomManualCardLookup.fullNumber("12", 70, "012", "071", pokeWallet = true)).isEqualTo("012/071")
        assertThat(RoomManualCardLookup.fullNumber("12", 70, "012", null, pokeWallet = true)).isEqualTo("012/070")
        // TCGdex: o total oficial da coleção vale.
        assertThat(RoomManualCardLookup.fullNumber("041", 86, "041", "088")).isEqualTo("041/086")
    }

    // ------------------------------------------------------------------ catálogo falso

    private fun set(id: String, lang: String, name: String, code: String?, printedTotal: Int?, total: Int) = CatalogSetEntity(
        id = id, lang = lang, name = name, printedTotal = printedTotal, total = total, printedCode = code, syncedAt = 1L,
    )

    private fun card(id: String, lang: String, localId: String, name: String, setId: String, rarity: String? = null) =
        CatalogCardEntity(id = id, lang = lang, localId = localId, name = name, setId = setId, rarity = rarity, syncedAt = 1L)

    @Suppress("UNCHECKED_CAST")
    private fun fakeDao(): CatalogDao =
        Proxy.newProxyInstance(CatalogDao::class.java.classLoader, arrayOf(CatalogDao::class.java)) { _, method, args ->
            val a = args.orEmpty()
            when (method.name) {
                "searchSets" -> {
                    val q = (a[1] as String).lowercase()
                    sets.filter { s ->
                        s.lang == a[0] && (s.name.lowercase().contains(q) || s.printedCode?.lowercase()?.contains(q) == true ||
                            s.id.lowercase().startsWith(q))
                    }.take(a[2] as Int)
                }
                "findSetIdByPrintedCode" -> sets.firstOrNull { it.printedCode == a[0] }?.id
                "findSetIdByLoosePrintedCode" -> sets.firstOrNull { it.printedCode?.replace(".", "") == a[0] }?.id
                "findPrintedCodeFromMap" -> null
                "countCardsByLang" -> cards.count { it.lang == a[0] }
                "findCardsBySet" -> cards.filter { it.setId == a[0] && it.lang == a[1] }
                "findCardsByIds" -> cards.filter { it.id in (a[0] as List<String>) && it.lang == a[1] }
                "findCardsByNameAndLocalIds" -> cards.filter { it.lang == a[0] && it.name.contains(a[1] as String) && it.localId in (a[2] as List<String>) }
                "findCardsByLocalIdsAndPrintedTotal" -> cards.filter { c ->
                    c.lang == a[2] && c.localId in (a[0] as List<String>) && sets.any { it.id == c.setId && it.printedTotal == a[1] }
                }
                "findPokeWalletCardsByLocalIds" -> cards.filter { it.lang == a[0] && it.id.startsWith("pw-") && it.localId in (a[1] as List<String>) }
                "findSetInAllLanguages" -> sets.filter { it.id == a[0] }
                "findSetPrintedTotal" -> sets.firstOrNull { it.id == a[0] }?.printedTotal
                "searchCardsByName" -> flowOf(cards.filter { it.lang == a[0] && it.name.contains(a[1] as String) })
                else -> error("Consulta não esperada no teste: ${method.name}")
            }
        } as CatalogDao

    @Test
    fun `numero digitado mantem os zeros a esquerda`() {
        assertThat(RoomManualCardLookup.fullNumber("36", null, "036", null)).isEqualTo("036")
        assertThat(RoomManualCardLookup.fullNumber("36", null, "036", "103")).isEqualTo("036/103")
        assertThat(RoomManualCardLookup.fullNumber("36", 103, "36", null, pokeWallet = true)).isEqualTo("036/103")
        assertThat(RoomManualCardLookup.fullNumber("246", 208, "246", null, pokeWallet = true)).isEqualTo("246/208")
    }
}
