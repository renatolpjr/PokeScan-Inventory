package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.domain.inventory.CardMatch
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Carrossel de cartas possíveis (revisão rápida e escolha no detalhe). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class CarrosselCartasUiTest {

    @get:Rule
    val compose = createComposeRule()

    private fun opcoes(n: Int) = (1..n).map { OpcaoCartaUi(id = "c$it", nome = "Carta $it", detalhe = "0$it/071", imagemUrl = null) }

    @Test
    fun `mais de 3 opcoes mostra quantas sao e a ultima pode ser escolhida`() {
        val escolhidas = mutableListOf<String>()
        compose.setContent {
            PokeScanTheme { CarrosselCartas(opcoes = opcoes(8), onEscolher = { escolhidas += it }) }
        }

        compose.onNodeWithTag(CARROSSEL_CONTADOR_TAG).assertIsDisplayed()
        compose.onNodeWithText("8 opções · deslize para ver todas").assertIsDisplayed()

        compose.onNodeWithTag(CARROSSEL_CARTAS_TAG).performScrollToIndex(7)
        compose.onNodeWithContentDescription("Candidata Carta 8").performClick()
        assertThat(escolhidas).containsExactly("c8")
    }

    @Test
    fun `ate 3 opcoes nao mostra o contador`() {
        compose.setContent {
            PokeScanTheme { CarrosselCartas(opcoes = opcoes(3), onEscolher = {}) }
        }
        compose.onNodeWithTag(CARROSSEL_CONTADOR_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription("Candidata Carta 3").assertIsDisplayed()
    }

    @Test
    fun `escolha no detalhe devolve a carta tocada e agora nao dispensa`() {
        val escolhidas = mutableListOf<CardMatch>()
        var dispensou = false
        val cartas = listOf("SV2P-079" to "Rabsca", "SV5M-079" to "Excadrill").map { (id, nome) ->
            CardMatch(
                tcgdexId = id,
                language = "ja",
                name = nome,
                setId = id.substringBefore('-'),
                setName = null,
                setCode = id.substringBefore('-'),
                fullNumber = "079/071",
                rarity = "AR",
                imageUrl = null,
            )
        }
        compose.setContent {
            PokeScanTheme {
                EscolhaDeCartaCard(opcoes = cartas, onEscolher = { escolhidas += it }, onDispensar = { dispensou = true })
            }
        }

        compose.onNodeWithTag(ESCOLHA_DE_CARTA_TAG).assertIsDisplayed()
        compose.onNodeWithText("Qual destas é a carta?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Carta Excadrill").performClick()
        assertThat(escolhidas.map { it.tcgdexId }).containsExactly("SV5M-079")

        compose.onNodeWithText("Agora não").performClick()
        assertThat(dispensou).isTrue()
    }
}
