package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.CardMatch
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Formulário de edição: número completo e autopreenchimento pela carta do catálogo. */
class CardDetailEditTest {

    private val pikachu = CardMatch(
        tcgdexId = "pw-pikachu",
        language = "zh-tw",
        name = "Pikachu",
        setId = "pw--245",
        setName = "30th Celebration",
        setCode = "30THC",
        fullNumber = "036/103",
        rarity = null,
        imageUrl = "https://api.pokewallet.io/images/pikachu?size=low",
    )

    @Test
    fun `numero mostrado e o completo do item ou do catalogo`() {
        assertThat(numeroCompleto("36", "036/103")).isEqualTo("036/103")
        assertThat(numeroCompleto("036/103", "36")).isEqualTo("036/103")
        assertThat(numeroCompleto("36", null)).isEqualTo("36")
        assertThat(numeroCompleto(null, "041/086")).isEqualTo("041/086")
        assertThat(numeroCompleto(null, null)).isEmpty()
    }

    @Test
    fun `carta do catalogo preenche nome colecao numero e mantem preco quantidade e condicao`() {
        val antes = CardDetailUiState(
            nome = "大護符", colecao = "SK", numero = "36", raridade = "Comum",
            preco = "12,50", quantidade = "3", condicao = "LP", sku = "ABC",
        )
        val depois = preencherComCarta(antes, pikachu, manter = emptySet())

        assertThat(depois.nome).isEqualTo("Pikachu")
        assertThat(depois.colecao).isEqualTo("30th Celebration")
        assertThat(depois.colecaoId).isEqualTo("pw--245")
        assertThat(depois.numero).isEqualTo("036/103")
        // Sem raridade no catálogo: a do item fica (a integração completa depois, se tiver).
        assertThat(depois.raridade).isEqualTo("Comum")
        assertThat(depois.identidade?.setCode).isEqualTo("30THC")
        assertThat(listOf(depois.preco, depois.quantidade, depois.condicao, depois.sku)).containsExactly("12,50", "3", "LP", "ABC").inOrder()
        assertThat(depois.podeSalvar).isTrue()
    }

    @Test
    fun `nome digitado a mao pede confirmacao antes de ser trocado`() {
        val estado = CardDetailUiState(nome = "Pikachu 30 anos", raridade = "Promo")
        val conflitos = conflitosComDigitados(estado, pikachu.copy(rarity = "Comum"), setOf(CampoDigitado.NOME, CampoDigitado.RARIDADE))
        assertThat(conflitos).hasSize(2)
        assertThat(conflitos.first()).contains("Pikachu 30 anos")

        // "Manter o meu": o resto é preenchido e o digitado fica.
        val mantido = preencherComCarta(estado, pikachu, manter = setOf(CampoDigitado.NOME))
        assertThat(mantido.nome).isEqualTo("Pikachu 30 anos")
        assertThat(mantido.numero).isEqualTo("036/103")

        // Nome que não foi digitado (veio do reconhecimento) é trocado sem perguntar.
        assertThat(conflitosComDigitados(estado, pikachu, emptySet())).isEmpty()
        // Digitado igual ao do catálogo também não pergunta.
        assertThat(conflitosComDigitados(CardDetailUiState(nome = "pikachu"), pikachu, setOf(CampoDigitado.NOME))).isEmpty()
    }

    @Test
    fun `mensagem do reprocessamento`() {
        val item = ScannedCardItem(
            id = "n", batchId = "b", tcgdexId = "pw-pikachu", sku = "s", name = "Pikachu", cardNumber = "036/103",
            confidenceScore = 84, reviewStatus = ReviewStatus.AUTO_APPROVED, createdAt = 1, updatedAt = 1,
        )
        assertThat(descreverReprocessamento(item)).isEqualTo("Pikachu 036/103 (84%), aprovada.")
        assertThat(descreverReprocessamento(item.copy(reviewStatus = ReviewStatus.NEEDS_REVIEW))).endsWith("para revisão.")
        assertThat(descreverReprocessamento(null)).contains("fila")
    }
}
