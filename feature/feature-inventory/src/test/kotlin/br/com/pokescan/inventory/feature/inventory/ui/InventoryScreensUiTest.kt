package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Telas sem ViewModel testadas na JVM (Robolectric): o que aparece e que ação cada toque gera. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class InventoryScreensUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `inventario mostra totais e as cartas da secao`() {
        compose.setContent {
            InventoryScreen(
                state = estadoDePrevia,
                atualizacaoPrecos = PriceUpdateState(),
                snackbarHostState = SnackbarHostState(),
                onAction = {},
                onOpenDetail = {},
                onOpenQuickReview = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("3 cartas").assertIsDisplayed()
        compose.onNodeWithText("1 pendentes de revisão").assertIsDisplayed()
        compose.onNodeWithText("Gourgeist ex").assertIsDisplayed()
        compose.onNodeWithText("Liepard").assertIsDisplayed()
    }

    @Test
    fun `abas na ordem Todas, Revisar, Prontas com Todas selecionada`() {
        compose.setContent {
            InventoryScreen(
                state = estadoDePrevia,
                atualizacaoPrecos = PriceUpdateState(),
                snackbarHostState = SnackbarHostState(),
                onAction = {},
                onOpenDetail = {},
                onOpenQuickReview = {},
                onOpenCatalog = {},
            )
        }

        val todas = compose.onNodeWithText("Todas (2)").assertIsSelected().getUnclippedBoundsInRoot().left
        val revisar = compose.onNodeWithText("Revisar (1)").assertIsNotSelected().getUnclippedBoundsInRoot().left
        val prontas = compose.onNodeWithText("Prontas (1)").assertIsNotSelected().getUnclippedBoundsInRoot().left
        assertThat(todas).isLessThan(revisar)
        assertThat(revisar).isLessThan(prontas)
    }

    @Test
    fun `tocar na carta abre o detalhe e revisao rapida abre a fila`() {
        val abertos = mutableListOf<String>()
        var revisaoAberta = false
        compose.setContent {
            InventoryScreen(
                state = estadoDePrevia,
                atualizacaoPrecos = PriceUpdateState(),
                snackbarHostState = SnackbarHostState(),
                onAction = {},
                onOpenDetail = { abertos += it },
                onOpenQuickReview = { revisaoAberta = true },
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("Liepard").performClick()
        compose.onNodeWithText("Revisão rápida").performClick()

        assertThat(abertos).containsExactly("2")
        assertThat(revisaoAberta).isTrue()
    }

    @Test
    fun `no modo selecao tocar na carta alterna a selecao em vez de abrir`() {
        val acoes = mutableListOf<InventoryAction>()
        val abertos = mutableListOf<String>()
        compose.setContent {
            InventoryScreen(
                state = estadoDePrevia.copy(selecionando = true),
                atualizacaoPrecos = PriceUpdateState(),
                snackbarHostState = SnackbarHostState(),
                onAction = { acoes += it },
                onOpenDetail = { abertos += it },
                onOpenQuickReview = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("Gourgeist ex").performClick()

        assertThat(acoes).contains(InventoryAction.AlternarItem("1"))
        assertThat(abertos).isEmpty()
    }

    @Test
    fun `excluir selecionadas pede confirmacao antes de agir`() {
        val acoes = mutableListOf<InventoryAction>()
        compose.setContent {
            InventoryScreen(
                state = estadoDePrevia.copy(selecionando = true, selecionados = setOf("1")),
                atualizacaoPrecos = PriceUpdateState(),
                snackbarHostState = SnackbarHostState(),
                onAction = { acoes += it },
                onOpenDetail = {},
                onOpenQuickReview = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("Excluir").performClick()
        assertThat(acoes).doesNotContain(InventoryAction.ExcluirSelecionados)

        compose.onNodeWithText("Excluir 1 carta(s)?").assertIsDisplayed()
        // O chip "Excluir" continua na tela; o botão do diálogo é o último nó com esse texto.
        compose.onAllNodesWithText("Excluir").onLast().performClick()
        assertThat(acoes).contains(InventoryAction.ExcluirSelecionados)
    }

    @Test
    fun `revisao rapida confirma a candidata tocada`() {
        val acoes = mutableListOf<QuickReviewAction>()
        val candidata = CandidatoRapidoUi(
            tcgdexId = "sv06.5-041",
            nome = "Gourgeist ex (catálogo)",
            numeroColecao = "041/086",
            colecao = "Crimson Haze",
            raridade = null,
            imagemUrl = null,
        )
        compose.setContent {
            QuickReviewScreen(
                state = QuickReviewUiState(
                    carregando = false,
                    fila = itensDePrevia,
                    itemAtual = itensDePrevia.first(),
                    candidatos = listOf(candidata),
                    total = 2,
                ),
                snackbarHostState = SnackbarHostState(),
                onAction = { acoes += it },
                onOpenDetail = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("1 de 2 pendentes").assertIsDisplayed()
        compose.onNodeWithText("Gourgeist ex (catálogo)").performClick()

        assertThat(acoes).contains(QuickReviewAction.Confirmar(candidata))
    }

    @Test
    fun `lixeira da revisao rapida so exclui depois de confirmar`() {
        val acoes = mutableListOf<QuickReviewAction>()
        compose.setContent {
            QuickReviewScreen(
                state = QuickReviewUiState(
                    carregando = false,
                    fila = itensDePrevia,
                    itemAtual = itensDePrevia.first(),
                    total = 2,
                ),
                snackbarHostState = SnackbarHostState(),
                onAction = { acoes += it },
                onOpenDetail = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithContentDescription("Excluir esta carta").performClick()
        assertThat(acoes).doesNotContain(QuickReviewAction.ExcluirAtual)

        compose.onNodeWithText("Excluir").performClick()
        assertThat(acoes).contains(QuickReviewAction.ExcluirAtual)
    }

    @Test
    fun `revisao finalizada mostra o resumo`() {
        compose.setContent {
            QuickReviewScreen(
                state = QuickReviewUiState(carregando = false, finalizado = true, confirmados = 5, pulados = 1),
                snackbarHostState = SnackbarHostState(),
                onAction = {},
                onOpenDetail = {},
                onOpenCatalog = {},
            )
        }

        compose.onNodeWithText("Revisão finalizada").assertIsDisplayed()
        compose.onNodeWithText("Confirmadas: 5").assertIsDisplayed()
    }
}
