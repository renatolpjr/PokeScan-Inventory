package br.com.pokescan.inventory.data.inventory.carddata

import br.com.pokescan.inventory.core.network.dto.CardDetalheDto
import br.com.pokescan.inventory.core.network.dto.CardSetRefDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardInfoDto
import br.com.pokescan.inventory.domain.inventory.carddata.CardLookupKey
import br.com.pokescan.inventory.domain.inventory.carddata.FailureKind
import br.com.pokescan.inventory.domain.inventory.carddata.FetchOutcome
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardDataAdaptersTest {

    /** Resultados como os da busca real `GET /search?q=CRI 041` (04/12/2026), só com o que importa. */
    private val growlithe = PokeWalletCardDto(
        id = "pk_growlithe",
        cardInfo = PokeWalletCardInfoDto(
            name = "Hisuian Growlithe - 041/066",
            setName = "SV5a: Crimson Haze",
            setCode = "SV5a",
            setId = "23602",
            cardNumber = "041/066",
            rarity = "Common",
            cardType = "Fighting",
            hp = "80.0",
            productType = "card",
        ),
    )
    private val gourgeist = PokeWalletCardDto(
        id = "pk_gourgeist",
        cardInfo = PokeWalletCardInfoDto(
            name = "Gourgeist ex - 041/086",
            cleanName = "Gourgeist ex 041 086",
            setName = "Chaos Rising",
            setCode = "CRI",
            setId = "24655",
            cardNumber = "041/086",
            rarity = "Double Rare",
            cardType = "Psychic",
            hp = "270.0",
            attacks = listOf("[P] Horrifying Rondo (30+)<br> This attack does 50 more damage."),
            productType = "card",
        ),
    )

    @Test
    fun `escolhe a carta da colecao certa entre resultados com o mesmo numero`() {
        val key = CardLookupKey("CRI", "041", 86, "Gourgeist ex")
        val best = PokeWalletCardAdapter.pickBest(listOf(growlithe, gourgeist), key)
        assertThat(best?.id).isEqualTo("pk_gourgeist")
    }

    @Test
    fun `nenhum resultado bate`() {
        val key = CardLookupKey("DLR", "065", 103, "Liepard")
        assertThat(PokeWalletCardAdapter.pickBest(listOf(growlithe, gourgeist), key)).isNull()
    }

    @Test
    fun `converte o resultado da PokeWallet para CardData`() {
        val data = PokeWalletCardAdapter.toCardData(gourgeist, "me04-041", "pt", fetchedAt = 5L)
        assertThat(data.tcgdexId).isEqualTo("me04-041")
        assertThat(data.name).isEqualTo("Gourgeist ex")
        assertThat(data.setCode).isEqualTo("CRI")
        assertThat(data.number).isEqualTo("041")
        assertThat(data.printedTotal).isEqualTo(86)
        assertThat(data.rarity).isEqualTo("Double Rare")
        assertThat(data.hp).isEqualTo(270)
        assertThat(data.types).containsExactly("Psychic")
        assertThat(data.attacks.single()).doesNotContain("<br>")
        assertThat(data.externalId).isEqualTo("pk_gourgeist")
        assertThat(data.imageUrl).isEqualTo("https://api.pokewallet.io/images/pk_gourgeist?size=low")
    }

    @Test
    fun `sigla numerica da PokeWallet nao vira sigla`() {
        val dto = gourgeist.copy(cardInfo = gourgeist.cardInfo.copy(setCode = "24655"))
        assertThat(PokeWalletCardAdapter.toCardData(dto, "me04-041", "pt", 0L).setCode).isNull()
    }

    @Test
    fun `converte o detalhe da TCGdex com imagem em baixa resolucao`() {
        val dto = CardDetalheDto(
            id = "me04-041",
            localId = "041",
            name = "Gourgeist ex",
            image = "https://assets.tcgdex.net/pt/me/me04/041",
            rarity = "Dupla Rara",
            hp = 270,
            types = listOf("Psíquico"),
            set = CardSetRefDto(id = "me04", name = "Caos Ascendente"),
        )
        val data = TcgdexCardAdapter.toCardData(dto, "pt", fetchedAt = 1L, setCode = "CRI", printedTotal = 86)
        assertThat(data.imageUrl).isEqualTo("https://assets.tcgdex.net/pt/me/me04/041/low.webp")
        assertThat(data.setName).isEqualTo("Caos Ascendente")
        assertThat(data.rarity).isEqualTo("Dupla Rara")
    }

    @Test
    fun `codigos HTTP viram resultados`() {
        assertThat(outcomeForHttp(404)).isEqualTo(FetchOutcome.NotFound)
        assertThat((outcomeForHttp(429) as FetchOutcome.Failed).kind).isEqualTo(FailureKind.RATE_LIMITED)
        assertThat((outcomeForHttp(401) as FetchOutcome.Failed).kind).isEqualTo(FailureKind.UNAUTHORIZED)
        assertThat((outcomeForHttp(503) as FetchOutcome.Failed).kind).isEqualTo(FailureKind.SERVER)
    }
}
