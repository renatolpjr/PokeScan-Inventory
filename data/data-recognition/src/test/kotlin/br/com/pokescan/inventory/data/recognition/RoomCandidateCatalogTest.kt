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

    @Test
    fun `total 070 lido tambem traz a colecao de 71 cartas e a do total exato vem primeiro`() = runTest {
        // Caso real: "012/071" com o 1 lido como 0. Antes só a coleção de 70 cartas era candidata.
        val extraSets = sets + listOf(set("sv2p", null, total = 101, printedTotal = 71), set("dm", null, total = 70, printedTotal = 70))
        val extraCards = cards + listOf(card("sv2p-012", "012", "Lechonk", "sv2p"), card("dm-012", "012", "Charmander", "dm"))
        val withNeighbours = RoomCandidateCatalog(fakeDao(extraCards, extraSets), PrintedCodeResolver(emptyMap()))

        val fields = OcrFields(cardNumber = "012", cardTotal = "070")
        assertThat(withNeighbours.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("dm-012", "sv2p-012").inOrder()

        // Só a de 71 no catálogo: ela é achada mesmo com o total lido errado.
        val only71 = RoomCandidateCatalog(
            fakeDao(cards + card("sv2p-012", "012", "Lechonk", "sv2p"), sets + set("sv2p", null, total = 101, printedTotal = 71)),
            PrintedCodeResolver(emptyMap()),
        )
        assertThat(only71.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("sv2p-012")
    }

    @Test
    fun `numero 017 lido tambem traz a 117 da colecao do total`() = runTest {
        val pcg4 = RoomCandidateCatalog(
            fakeDao(
                cards + listOf(card("PCG4-17", "17", "Pidgeot", "PCG4"), card("PCG4-117", "117", "Charizard", "PCG4")),
                sets + set("PCG4", null, total = 120, printedTotal = 106),
            ),
            PrintedCodeResolver(emptyMap()),
        )
        val fields = OcrFields(cardNumber = "017", cardTotal = "106")
        assertThat(pcg4.findCandidates(fields, zh).map { it.tcgdexId }).containsExactly("PCG4-17", "PCG4-117").inOrder()
    }

    @Test
    fun `japones SV8 com o 1 do 117 lido como letra traz a carta do nome lido`() = runTest {
        // Caso real (07/12/2026): rodapé "HSV8 D17/106 AR", nome "「ナマケロ"; a carta é SV8 117/106.
        val ja = "ja"
        fun jaCard(id: String, localId: String, name: String, setId: String) =
            CatalogCardEntity(id = id, lang = ja, localId = localId, name = name, setId = setId, syncedAt = 1L)
        val jaSets = listOf(
            CatalogSetEntity(id = "SV8", lang = ja, name = "超電ブレイカー", printedTotal = 106, total = 138, printedCode = null, syncedAt = 1L),
            CatalogSetEntity(id = "PCG4", lang = ja, name = "金の空、銀の海", printedTotal = 106, total = 106, printedCode = null, syncedAt = 1L),
        )
        val jaCards = listOf(
            jaCard("SV8-017", "017", "ホゲータ", "SV8"),
            jaCard("SV8-117", "117", "ナマケロ", "SV8"),
            jaCard("PCG4-017", "017", "猟犬", "PCG4"),
        )
        val catalog = RoomCandidateCatalog(fakeDao(jaCards, jaSets), PrintedCodeResolver(emptyMap()))
        val lines = listOf(
            br.com.pokescan.inventory.domain.recognition.model.OcrLine("「ナマケロ", 0.40f, 0.06f, 0.04f),
            br.com.pokescan.inventory.domain.recognition.model.OcrLine("HSV8 D17/106 AR Xのはおあに", 0.30f, 0.95f, 0.015f),
        )
        val fields = CardTextParser.parse(lines)

        // Com a sigla (id da coleção japonesa): a carta do nome lido vem antes da do número lido.
        assertThat(catalog.resolveSetIdFor(fields, ja)).isEqualTo("SV8")
        assertThat(catalog.findCandidates(fields, ja).map { it.tcgdexId }.first()).isEqualTo("SV8-117")
        // Sem a sigla: nome + número "vizinho".
        assertThat(catalog.findCandidates(fields.copy(setCode = null), ja).map { it.tcgdexId }).containsExactly("SV8-117")
    }

    /** Catálogo japonês como está no aparelho (07/12/2026), só com as cartas dos casos reais. */
    private fun japaneseCatalog(): RoomCandidateCatalog {
        val ja = "ja"
        fun s(id: String, printedTotal: Int) =
            CatalogSetEntity(id = id, lang = ja, name = id, printedTotal = printedTotal, total = printedTotal + 30, printedCode = null, syncedAt = 1L)
        fun c(setId: String, localId: String, name: String) =
            CatalogCardEntity(id = "$setId-$localId", lang = ja, localId = localId, name = name, setId = setId, syncedAt = 1L)
        val sets = listOf(s("SV8", 106), s("SV9a", 63), s("M1L", 63), s("M1S", 63), s("M5", 81), s("SV1S", 78), s("SV1V", 78), s("SV2D", 71), s("SV2P", 71))
        val cards = listOf(
            c("SV8", "075", "モモワロウ"), c("SV9a", "075", "ペパーのヨクバリス"), c("M1L", "075", "デカグース"),
            c("M1S", "075", "ヌイコグマ"), c("M1L", "073", "ハガネール"), c("M1L", "078", "メガルカリオex"),
            c("SV9a", "078", "ヘイラッシャex"), c("M5", "092", "ドデカバシ"), c("M5", "090", "ザルード"),
            c("SV1S", "088", "ガケガニ"), c("SV1V", "088", "マフィティフ"), c("SV1S", "083", "ラルトス"),
            c("SV1V", "083", "ウデッポウ"), c("SV2D", "082", "ハッサム"), c("SV2P", "082", "ゴースト"),
        )
        return RoomCandidateCatalog(fakeDao(cards, sets), PrintedCodeResolver(emptyMap()))
    }

    private fun footer(text: String, name: String? = null) = CardTextParser.parse(
        listOfNotNull(
            name?.let { br.com.pokescan.inventory.domain.recognition.model.OcrLine(it, 0.40f, 0.06f, 0.04f) },
            br.com.pokescan.inventory.domain.recognition.model.OcrLine(text, 0.40f, 0.95f, 0.015f),
            // Texto da carta com kana (o rodapé sozinho às vezes não tem).
            br.com.pokescan.inventory.domain.recognition.model.OcrLine("にげる", 0.20f, 0.80f, 0.015f),
        ),
    )

    @Test
    fun `075 barra 06 cortado com nome sujo acha a ペパーのヨクバリス da SV9a e nao a SV8`() = runTest {
        // Foto 20261207_114803: "0svfaの75/06AR", nome "のヨクパリス" (パ no lugar de バ).
        val fields = footer("0svfaの75/06AR 62025 Pokémon/Nintendo/Creatures/GAME FREAK.", "のヨクパリス")
        assertThat(japaneseCatalog().findCandidates(fields, "ja").map { it.tcgdexId }).containsExactly("SV9a-075")
    }

    @Test
    fun `M5 com zero lido o e parentese no total acha a 092 barra 081`() = runTest {
        // Foto 20261205_132311: "JM5o92/08)", nome "ドテカパシ" (ドデカバシ).
        val fields = footer("lvg mf始kudb JM5o92/08) AR TRnカ)=30 にる 02026 Pokémon/Nintendo/Creatures/GAME FREAK.", "ドテカパシ")
        assertThat(japaneseCatalog().findCandidates(fields, "ja").map { it.tcgdexId }).containsExactly("M5-092")
    }

    @Test
    fun `ultimo digito lido como letra e o nome desempata`() = runTest {
        // Foto 20261205_132335: "DIL07B/063", nome "カネール、" → ハガネール M1L 073/063.
        val fields = footer("3品x2 |カの-30) DIL07B/063 AR 2025 Pokémon/Nintendo/Creatures/GAME FREAK", "カネール、")
        assertThat(japaneseCatalog().findCandidates(fields, "ja").map { it.tcgdexId }).containsExactly("M1L-073")
    }

    @Test
    fun `088 barra 079 sem nome traz tambem a 083 barra 078`() = runTest {
        // Foto 20261205_130741: "GvlV 088/079AR" (SV1V 083/078); sem nome, a imagem decide.
        val fields = footer("A10 2023 Pokémon/Nintendo/Creatures/GAME FREAK. GvlV 088/079AR")
        assertThat(japaneseCatalog().findCandidates(fields, "ja").map { it.tcgdexId }).contains("SV1V-083")
    }

    @Test
    fun `sigla japonesa torta casa pela semelhanca entre as colecoes com o numero`() = runTest {
        // Foto 20261207_115035: "GSV20o82/070" = SV2D 082/071.
        val fields = footer("GSV20o82/070 AR 110 aaの-30")
        assertThat(japaneseCatalog().resolveSetIdFor(fields, "ja")).isEqualTo("SV2D")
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
    private fun fakeDao(
        cards: List<CatalogCardEntity> = this.cards,
        sets: List<CatalogSetEntity> = this.sets,
    ): CatalogDao =
        Proxy.newProxyInstance(CatalogDao::class.java.classLoader, arrayOf(CatalogDao::class.java)) { _, method, args ->
            val a = args.orEmpty()
            when (method.name) {
                "findSetIdByPrintedCode" -> sets.firstOrNull { it.printedCode == a[0] }?.id
                "findSetIdByLoosePrintedCode" -> sets.firstOrNull { it.printedCode?.replace(".", "") == a[0] }?.id
                "countCardsByLang" -> cards.size
                "findCardsBySet" -> cards.filter { it.setId == a[0] && it.lang == a[1] }
            "findCardsByLocalIds" -> cards.filter { it.lang == a[0] && it.localId in (a[1] as List<String>) }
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
