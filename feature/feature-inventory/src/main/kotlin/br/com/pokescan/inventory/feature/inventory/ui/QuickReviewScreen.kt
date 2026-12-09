package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import br.com.pokescan.inventory.core.designsystem.LoadingState
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import br.com.pokescan.inventory.core.designsystem.ObserveAsEvents
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.core.designsystem.ThemePreviews

@Composable
fun QuickReviewRoute(
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenCatalog: () -> Unit = {},
    viewModel: QuickReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserveAsEvents(viewModel.eventos) { evento ->
        if (evento is InventoryEvent.FotoGirada) {
            // Foto girada: oferece reconhecer de novo a carta da frente com a foto na posição certa.
            val resposta = snackbarHostState.showSnackbar(
                message = evento.mensagem,
                actionLabel = ACAO_REPROCESSAR,
                duration = SnackbarDuration.Long,
            )
            if (resposta == SnackbarResult.ActionPerformed) viewModel.onAction(QuickReviewAction.ReprocessarAtual)
        } else {
            snackbarHostState.showSnackbar(evento.mensagem)
        }
    }

    QuickReviewScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
        onOpenDetail = onOpenDetail,
        onOpenCatalog = onOpenCatalog,
        modifier = modifier,
    )
}

/** Revisão rápida sem ViewModel (prévias e testes de UI). */
@Composable
internal fun QuickReviewScreen(
    state: QuickReviewUiState,
    snackbarHostState: SnackbarHostState,
    onAction: (QuickReviewAction) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }) { padding ->
        when {
            state.carregando -> LoadingState("Carregando revisão rápida...", modifier.padding(padding))

            state.finalizado || state.fila.isEmpty() -> Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(PokeScanTheme.statusColors.successContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        tint = PokeScanTheme.statusColors.onSuccessContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Text("Revisão finalizada", style = MaterialTheme.typography.headlineSmall)
                SectionCard(modifier = Modifier.padding(top = Spacing.s)) {
                    Column(
                        modifier = Modifier.padding(Spacing.l),
                        verticalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
                        LinhaResumo("Confirmadas: ${state.confirmados}")
                        LinhaResumo("Enviadas para edição manual: ${state.pulados}")
                        if (state.excluidos > 0) LinhaResumo("Excluídas: ${state.excluidos}")
                        if (state.reprocessados > 0) LinhaResumo("Enviadas para reprocessar: ${state.reprocessados}")
                    }
                }
            }

            else -> ReviewCarousel(
                state = state,
                modifier = modifier.fillMaxSize().padding(padding),
                onPage = { onAction(QuickReviewAction.IrPara(it)) },
                onConfirm = { onAction(QuickReviewAction.Confirmar(it)) },
                onEdit = { itemId ->
                    onOpenDetail(itemId)
                    onAction(QuickReviewAction.RejeitarEEditar)
                },
                onNext = { onAction(QuickReviewAction.Pular) },
                onDelete = { onAction(QuickReviewAction.ExcluirAtual) },
                onOpenCatalog = onOpenCatalog,
                onReprocess = { onAction(QuickReviewAction.ReprocessarAtual) },
                onRotatePhoto = { itemId, graus -> onAction(QuickReviewAction.GirarFoto(itemId, graus)) },
            )
        }
    }
}

@Composable
private fun LinhaResumo(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyLarge.tabular)
}

@ThemePreviews
@Composable
private fun QuickReviewScreenPreview() {
    PokeScanTheme(dynamicColor = false) {
        QuickReviewScreen(
            state = QuickReviewUiState(
                carregando = false,
                fila = itensDePrevia,
                posicaoFila = 0,
                itemAtual = itensDePrevia.first(),
                candidatos = listOf(
                    CandidatoRapidoUi(tcgdexId = "sv06.5-041", nome = "Gourgeist ex", numeroColecao = "041/086", colecao = "Crimson Haze", raridade = null, imagemUrl = null),
                ),
                total = 2,
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
            onOpenDetail = {},
            onOpenCatalog = {},
        )
    }
}

@ThemePreviews
@Composable
private fun QuickReviewFinalizadaPreview() {
    PokeScanTheme(dynamicColor = false) {
        QuickReviewScreen(
            state = QuickReviewUiState(carregando = false, finalizado = true, confirmados = 5, pulados = 1),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
            onOpenDetail = {},
            onOpenCatalog = {},
        )
    }
}
