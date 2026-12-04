package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.ui.text.style.TextOverflow
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.core.model.Condition
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage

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

    ObserveAsEvents(viewModel.eventos) { evento -> snackbarHostState.showSnackbar(evento.mensagem) }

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
            state.carregando -> Box(
                modifier = modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { Text("Carregando revisão rápida...") }

            state.finalizado || state.fila.isEmpty() -> Column(
                modifier = modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Revisão finalizada", style = MaterialTheme.typography.headlineSmall)
                Text("Confirmadas: ${state.confirmados}")
                Text("Enviadas para edição manual: ${state.pulados}")
                if (state.excluidos > 0) Text("Excluídas: ${state.excluidos}")
                if (state.reprocessados > 0) Text("Enviadas para reprocessar: ${state.reprocessados}")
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
            )
        }
    }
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
