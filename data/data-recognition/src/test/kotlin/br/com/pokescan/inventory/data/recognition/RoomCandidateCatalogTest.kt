package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import br.com.pokescan.inventory.domain.recognition.CardTextParser
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Casos reais do Pikachu chinês "30th C 036/103" (selo especial "20/30") de 04/12/2026, com o
 * catálogo como ficou no aparelho: coleções da PokéWallet (`pw-`) e a TCGdex `zh-tw`.
 */
class RoomCandidateCatalogTest {

    private val zh = "zh-tw"

    private val sets = listOf(
        set("pw--245", "30THC", total = 165),
        set("pw--1", "151C", total = 192),
        set("pw--243", "CSV9.5C", total = 259),
        set("pw--240", "CBB4C", total = 192),
        // TCGdex zh-tw: coleção de 30 cartas impressas (onde estava o "大護符" 020/030).
        set("SK", null, total = 30, printedTotal = 30),
        // TCGdex ja: id = sigla impressa, printedCode vazio (como no aparelho em 05/12/2026).
        set("M2a", null, total = 250, printedTotal = 193, lang = "ja"),
        set("M2", null, total = 116, printedTotal = 80, lang = "ja"),
        set("SV10", null, total = 132, printedTotal = 98, lang = "ja"),
        set("SV4a", null, total = 360, printedTotal = 190, lang = "ja"),
        set("SV6", null, total = 133, printedTotal = 101, lang = "ja"),
        set("S12a", null, total = 258, printedTotal = 172, lang = "ja"),
    )
    private val cards = listOf(
        card("pw-pikachu", "36", "Pikachu", "pw--245"),
        card("pw-151-36", "36", "Kakuna", "pw--1"),
        card("pw-cbb-36", "36", "Snorlax", "pw--240"),
        card("pw-eevee", "246", "Eevee ex", "pw--243"),
        card("SK-020", "020", "大護符", "SK"),
        card("pw-151-20", "20", "Weedle", "pw--1"),
        card("M2a-207", "207", "チャーレム", "M2a", lang = "ja"),
        card("SV10-054", "054", "チャーレム", "SV10", lang = "ja"),
        card("SV4a-207", "207", "ミミッキュ", "SV4a", lang = "ja"),
        card("SV6-108", "108", "オーガポン", "SV6", lang = "ja"),
        card("S12a-176", "176", "オドリドリ", "S12a", lang = "ja"),
    )

    private val catalog = RoomCandidateCatalog(fakeDao(), PrintedCodeResolver(emptyMap()))

    @Test
    fun `marca lida torta J301C acha a colecao 30thC pela semelhanca e o numero`() = runTest {
        val fields = CardTextParser.parseText(
            "皮丘 全国圏茶No.0025鼠宝可多身高04m 体査 llus. Akira Komeyama 拠拠硬市直到出現反面 60ク J301C o36/103 (20/30 般類隊池有着小小的",
        )
        assertThat(fields.setCode).isEqualTo("J301C")
        assertThat(fields.cardNumber).isEqualTo("036")
        assertThat(fields.cardTotal).isEqualTo("103")

        assertThat(catalog.resolveSetIdFor(fields, zh)).isEqualTo("pw--245")
        assertThat(catalog.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("pw-pikachu")
    }

    @Test
    fun `J30h C036 barra 103 e HV95C 246 barra 208`() = runTest {
        val pikachu = CardTextParser.parseText("充由沖刺 Illus. Akira Komayama 拠拠硬市直到出現反面 J30h C036/103 (ゾ20/30, 50 触頼両油有着小小的由力袋")
        assertThat(catalog.findCandidates(pikachu, zh).map { it.tcgdexId }).containsExactly("pw-pikachu")

        val eevee = CardTextParser.parseText("特性虹色因子 文只宝可多。可以人手購中使出 lus. Natsuko Shajj 石英阿耀, HV95C 246/208 SAR 200")
        assertThat(catalog.resolveSetIdFor(eevee, zh)).isEqualTo("pw--243")
        assertThat(catalog.findCandidates(eevee, zh).map { it.tcgdexId }).containsExactly("pw-eevee")
    }

    @Test
    fun `chines procura primeiro nas colecoes da PokeWallet e a TCGdex nao ganha pelo 20 barra 30`() = runTest {
        // Só o selo "20/30" legível: antes caía em SK-020 (TCGdex, 30 cartas impressas).
        val fields = OcrFields(cardNumber = "20", cardTotal = "30")
        assertThat(catalog.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("pw-151-20")
    }

    @Test
    fun `sem nada da PokeWallet a TCGdex zh-tw ainda serve`() = runTest {
        val fields = OcrFields(cardNumber = "020", cardTotal = "030", setCode = null)
        val onlyTcgdex = RoomCandidateCatalog(fakeDao(cards = cards.filterNot { it.id.startsWith("pw-") }), PrintedCodeResolver(emptyMap()))
        assertThat(onlyTcgdex.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("SK-020")
    }

    @Test
    fun `sigla longe de todas nao escolhe colecao e o numero decide`() = runTest {
        // Marca ilegível: não arrisca uma coleção; as candidatas pelo número vão para o desempate visual.
        val fields = OcrFields(setCode = "QQQQQC", cardNumber = "036", cardTotal = "103")
        assertThat(catalog.resolveSetIdFor(fields, zh)).isNull()
        assertThat(catalog.findCandidates(fields, zh).map { it.tcgdexId }).contains("pw-pikachu")
    }

    @Test
    fun `sigla 30C de uma colecao de outro idioma nao tira o Pikachu chines`() = runTest {
        // "30C" está no mapa fixo apontando para uma coleção pt/en ("30th"), que não existe em zh-tw.
        val mapped = RoomCandidateCatalog(fakeDao(), PrintedCodeResolver(mapOf("3OC" to "cel25")))
        val fields = OcrFields(setCode = "30C", cardNumber = "036", cardTotal = "103")
        assertThat(mapped.resolveSetIdFor(fields, zh)).isNotEqualTo("cel25")
        assertThat(mapped.findCandidates(fields, zh).map { it.tcgdexId }).contains("pw-pikachu")
    }

    @Test
    fun `japones sigla M20 lida torta com 207 barra 193 acha a M2a e nao a Medicham da SV10`() = runTest {
        val fields = OcrFields(cardName = "チャーレム", setCode = "M20", cardNumber = "207", cardTotal = "193")
        assertThat(catalog.resolveSetIdFor(fields, "ja")).isEqualTo("M2a")
        assertThat(catalog.findCandidates(fields, "ja").map { it.tcgdexId }).containsExactly("M2a-207")
    }

    @Test
    fun `japones regulamentacao grudada HSV6 acha a SV6 e S12A acha a S12a pelo id`() = runTest {
        val sv6 = OcrFields(setCode = "HSV6", cardNumber = "108", cardTotal = "101")
        assertThat(catalog.resolveSetIdFor(sv6, "ja")).isEqualTo("SV6")
        assertThat(catalog.findCandidates(sv6, "ja").map { it.tcgdexId }).containsExactly("SV6-108")

        val oricorio = OcrFields(setCode = "S12A", cardNumber = "176", cardTotal = "172")
        assertThat(catalog.resolveSetIdFor(oricorio, "ja")).isEqualTo("S12a")
        assertThat(catalog.findCandidates(oricorio, "ja").map { it.tcgdexId }).containsExactly("S12a-176")
    }

    // ------------------------------------------------------------------ catálogo falso

    private fun set(id: String, code: String?, total: Int, printedTotal: Int? = null, lang: String = zh) = CatalogSetEntity(
        id = id, lang = lang, name = id, printedTotal = printedTotal, total = total, printedCode = code, syncedAt = 1L,
    )

    private fun card(id: String, localId: String, name: String, setId: String, lang: String = zh) = CatalogCardEntity(
        id = id, lang = lang, localId = localId, name = name, setId = setId, syncedAt = 1L,
    )

    /** CatalogDao só com as consultas que o RoomCandidateCatalog usa (as funções suspend respondem na hora). */
    @Suppress("UNCHECKED_CAST")
    private fun fakeDao(cards: List<CatalogCardEntity> = this.cards): CatalogDao =
        Proxy.newProxyInstance(CatalogDao::class.java.classLoader, arrayOf(CatalogDao::class.java)) { _, method, args ->
            val a = args.orEmpty()
            when (method.name) {
                "findSetIdByPrintedCode" -> sets.firstOrNull { it.printedCode == a[0] }?.id
                "findSetIdByLoosePrintedCode" -> sets.firstOrNull { it.printedCode?.replace(".", "") == a[0] }?.id
                "countCardsByLang" -> cards.size
                "findCardsBySet" -> cards.filter { it.setId == a[0] && it.lang == a[1] }
                "findCardsByNameAndLocalIds" -> cards.filter { it.lang == a[0] && it.name.contains(a[1] as String) && it.localId in (a[2] as List<String>) }
                "findCardsByLocalIdsAndPrintedTotal" -> cards.filter { c ->
                    c.lang == a[2] && c.localId in (a[0] as List<String>) && sets.any { it.id == c.setId && it.printedTotal == a[1] }
                }
                "findPokeWalletCardsByLocalIds" -> cards.filter { it.lang == a[0] && it.id.startsWith("pw-") && it.localId in (a[1] as List<String>) }
                "findSetInAllLanguages" -> sets.filter { it.id == a[0] }
                "findSetIdIgnoringCase" -> sets.firstOrNull { it.lang == a[0] && it.id.equals(a[1] as String, ignoreCase = true) }?.id
                "findSetsWithLocalIds" -> sets.filter { s ->
                    s.lang == a[0] && cards.any { it.setId == s.id && it.lang == s.lang && it.localId in (a[1] as List<String>) }
                }
                "findSetPrintedTotal" -> sets.firstOrNull { it.id == a[0] }?.printedTotal
                "searchCardsByName" -> flowOf(cards.filter { it.lang == a[0] && it.name.contains(a[1] as String) })
                else -> error("Consulta não esperada no teste: ${method.name}")
            }
        } as CatalogDao
}
