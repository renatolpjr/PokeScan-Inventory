package br.com.pokescan.inventory.data.inventory.catalog

import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardInfoDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetHeaderDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Dados como os das chamadas reais `GET /sets` e `GET /sets/-38` (04/12/2026). */
class PokeWalletCatalogMapperTest {

    private val ancientRoar = PokeWalletSetDto(
        name = "Ancient Roar",
        setCode = "CS5.1C",
        setId = "-38",
        cardCount = 23,
        numberCount = 23,
        language = "chn",
        releaseDate = "27th October, 2023",
    )

    private fun card(id: String, name: String, number: String?, type: String? = "card", rarity: String? = null) =
        PokeWalletCardDto(
            id = id,
            cardInfo = PokeWalletCardInfoDto(
                name = name,
                cleanName = name,
                setCode = "CS5.1C",
                cardNumber = number,
                rarity = rarity,
                productType = type,
                hp = "220.0",
                cardType = "Lightning",
            ),
        )

    @Test
    fun `colecao chinesa vira colecao do catalogo com id proprio e data ISO`() {
        val set = PokeWalletCatalogMapper.setEntity(ancientRoar, "zh-tw")
        assertThat(set.id).isEqualTo("pw--38")
        assertThat(set.lang).isEqualTo("zh-tw")
        assertThat(set.printedCode).isEqualTo("CS5.1C")
        assertThat(set.total).isEqualTo(23)
        assertThat(set.releaseDate).isEqualTo("2023-10-27")
        assertThat(set.syncedAt).isEqualTo(0L)
        assertThat(set.serieName).isEqualTo("PokéWallet")
    }

    @Test
    fun `datas em formatos variados`() {
        assertThat(PokeWalletCatalogMapper.isoDate("6 February 2026")).isEqualTo("2026-02-06")
        assertThat(PokeWalletCatalogMapper.isoDate("16th September 2026")).isEqualTo("2026-09-16")
        assertThat(PokeWalletCatalogMapper.isoDate("8th May, 2013")).isEqualTo("2013-05-08")
        assertThat(PokeWalletCatalogMapper.isoDate(null)).isNull()
        assertThat(PokeWalletCatalogMapper.isoDate("em breve")).isNull()
    }

    @Test
    fun `cartas viram cartas do catalogo sem selados e com imagem da PokeWallet`() {
        val cards = PokeWalletCatalogMapper.cardEntities(
            cards = listOf(
                card("b9f8", "Boltund V", "14", rarity = "Ultra Rare"),
                card("box1", "Booster Box", null, type = "sealed"),
                card("b9f8", "Boltund V", "14"),
            ),
            externalSetId = "-38",
            setName = "Ancient Roar",
            language = "zh-tw",
            syncedAt = 7L,
        )
        val boltund = cards.single()
        assertThat(boltund.id).isEqualTo("pw-b9f8")
        assertThat(boltund.setId).isEqualTo("pw--38")
        assertThat(boltund.localId).isEqualTo("14")
        assertThat(boltund.rarity).isEqualTo("Ultra Rare")
        assertThat(boltund.hp).isEqualTo(220)
        assertThat(boltund.types).containsExactly("Lightning")
        assertThat(boltund.imageBase).isEqualTo("https://api.pokewallet.io/images/b9f8")
    }

    @Test
    fun `numero com total vira localId e total impresso da colecao`() {
        val dtos = listOf(
            card("a", "Gourgeist ex - 041/086", "041/086"),
            card("b", "Pumpkaboo - 040/086", "040/086"),
            card("c", "Secret - 120/086", "120/086"),
        )
        val cards = PokeWalletCatalogMapper.cardEntities(dtos, "24655", "Chaos Rising", "en", 1L)
        assertThat(cards.map { it.localId }).containsExactly("041", "040", "120")
        assertThat(cards.first().name).isEqualTo("Gourgeist ex")
        assertThat(PokeWalletCatalogMapper.printedTotal(dtos)).isEqualTo(86)
        assertThat(PokeWalletCatalogMapper.printedTotal(listOf(card("x", "Energy", "7")))).isNull()
    }

    @Test
    fun `mescla o cabecalho com o que ja estava gravado`() {
        val existing: CatalogSetEntity = PokeWalletCatalogMapper.setEntity(ancientRoar, "zh-tw")
        val cards = PokeWalletCatalogMapper.cardEntities(listOf(card("a", "Boltund V", "14")), "-38", "Ancient Roar", "zh-tw", 9L)
        val merged = PokeWalletCatalogMapper.mergeSet(
            existing = existing,
            header = PokeWalletSetHeaderDto(name = "Ancient Roar", setCode = "CS5.1C", setId = "-38", totalCards = 23),
            externalSetId = "-38",
            language = "zh-tw",
            cards = cards,
            printedTotal = null,
            syncedAt = 9L,
        )
        assertThat(merged.total).isEqualTo(23)
        assertThat(merged.releaseDate).isEqualTo("2023-10-27")
        assertThat(merged.syncedAt).isEqualTo(9L)
        assertThat(merged.printedCode).isEqualTo("CS5.1C")
    }

    @Test
    fun `numero decimal e nome com sigla e numero da colecao chinesa 30th Celebration`() {
        // Como veio na sincronização real da coleção -245: "36.0" e "Pikachu (30thC 036)".
        val cards = PokeWalletCatalogMapper.cardEntities(
            cards = listOf(
                card("a4e3", "Pikachu (30thC 036)", "36.0"),
                card("dda6", "Eevee ex (CSV9.5C 246)", "246"),
                card("x", "Gourgeist ex - 041/086", "041/086"),
            ),
            externalSetId = "-245",
            setName = "30th Celebration - Simplified Chinese",
            language = "zh-tw",
            syncedAt = 1L,
        )
        assertThat(cards.map { it.localId }).containsExactly("36", "246", "041").inOrder()
        assertThat(cards.map { it.name }).containsExactly("Pikachu", "Eevee ex", "Gourgeist ex").inOrder()
        assertThat(PokeWalletCatalogMapper.localNumber("TG05")).isEqualTo("TG05")
        assertThat(PokeWalletCatalogMapper.cleanCardName("Mr. Mime (Jungle)")).isEqualTo("Mr. Mime (Jungle)")
    }

    @Test
    fun `sigla numerica nao vira sigla impressa`() {
        assertThat(PokeWalletCatalogMapper.printedCode("24655")).isNull()
        assertThat(PokeWalletCatalogMapper.printedCode("-38")).isNull()
        assertThat(PokeWalletCatalogMapper.printedCode("sv2a")).isEqualTo("SV2A")
    }
}
