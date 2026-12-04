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
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import br.com.pokescan.inventory.core.model.ReviewStatus

@Composable
fun InventoryRoute(
    onOpenDetail: (String) -> Unit,
    onOpenQuickReview: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCatalog: () -> Unit = {},
    viewModel: InventoryViewModel = hiltViewModel(),
    progressViewModel: PriceProgressViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val atualizacaoPrecos by progressViewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserveAsEvents(viewModel.eventos) { evento -> snackbarHostState.showSnackbar(evento.mensagem) }

    InventoryScreen(
        state = state,
        atualizacaoPrecos = atualizacaoPrecos,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
        onOpenDetail = onOpenDetail,
        onOpenQuickReview = onOpenQuickReview,
        onOpenCatalog = onOpenCatalog,
        modifier = modifier,
    )
}

/** Lista do Inventário sem ViewModel: recebe o estado e devolve ações (prévias e testes de UI). */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun InventoryScreen(
    state: InventoryUiState,
    atualizacaoPrecos: PriceUpdateState,
    snackbarHostState: SnackbarHostState,
    onAction: (InventoryAction) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenQuickReview: () -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmarExclusao by rememberSaveable { mutableStateOf<String?>(null) }

    if (state.carregando) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Carregando inventário...")
        }
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${state.totalCartas} cartas", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${state.totalPendentesRevisao} pendentes de revisão",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (state.totalPendentesRevisao > 0) {
                            Button(onClick = onOpenQuickReview) { Text("Revisão rápida") }
                        }
                    }
                }
            }
            if (atualizacaoPrecos.running) {
                item(key = "progresso-precos") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        PriceUpdateBanner(atualizacaoPrecos, Modifier.padding(12.dp))
                    }
                }
            }

            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InventoryTabs(state, onSelect = { onAction(InventoryAction.SelecionarAba(it)) })
                        if (state.selecionando) {
                            SelectionBar(
                                state = state,
                                onSelectAll = { onAction(InventoryAction.SelecionarTodosVisiveis) },
                                onClose = { onAction(InventoryAction.LimparSelecao) },
                                onMarkReviewed = { onAction(InventoryAction.MarcarSelecionadosRevisados) },
                                onReprocess = { onAction(InventoryAction.ReprocessarSelecionados) },
                                onCondition = { onAction(InventoryAction.AlterarCondicaoSelecionados(it)) },
                                onDelete = { confirmarExclusao = "selecionadas" },
                            )
                        } else {
                            FilterBar(
                                state = state,
                                onSearch = { onAction(InventoryAction.Buscar(it)) },
                                onLanguage = { onAction(InventoryAction.FiltrarIdioma(it)) },
                                onCollection = { onAction(InventoryAction.FiltrarColecao(it)) },
                                onGrouping = { onAction(InventoryAction.Agrupar(it)) },
                                onClear = { onAction(InventoryAction.LimparFiltros) },
                                onSelectMode = { onAction(InventoryAction.AlternarModoSelecao) },
                            )
                        }
                    }
                }
            }

            if (state.filtros.tab == InventoryTab.NAO_IDENTIFICADAS && state.idsVisiveis.isNotEmpty() && !state.selecionando) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Cartas que o app não reconheceu ficam separadas aqui. Reprocesse depois de " +
                                    "sincronizar o catálogo, ou exclua as fotos ruins.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            state.resumoMotivos.forEach { (sugestao, quantidade) ->
                                SugestaoCard(
                                    sugestao = sugestao,
                                    quantidade = quantidade,
                                    onOpenCatalog = onOpenCatalog,
                                    // Editar é por carta: no resumo, só o atalho do catálogo faz sentido.
                                    onEdit = null,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onAction(InventoryAction.ReprocessarTodasNaoIdentificadas) }, enabled = !state.processando) {
                                    Text("Reprocessar todas")
                                }
                                OutlinedButton(onClick = { confirmarExclusao = "nao_identificadas" }, enabled = !state.processando) {
                                    Text("Excluir todas")
                                }
                            }
                        }
                    }
                }
            }

            if (state.secoes.isEmpty()) {
                item {
                    Text(
                        state.mensagemVazia,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 32.dp),
                    )
                }
            }

            state.secoes.forEach { secao ->
                if (secao.nomeLote.isNotEmpty()) {
                    item(key = "header:${secao.batchId}") {
                        Text(
                            text = "${secao.nomeLote} (${secao.itens.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                items(secao.itens, key = { it.id }) { item ->
                    InventoryItemRow(
                        item = item,
                        selecionando = state.selecionando,
                        selecionado = item.id in state.selecionados,
                        onClick = {
                            if (state.selecionando) onAction(InventoryAction.AlternarItem(item.id)) else onOpenDetail(item.id)
                        },
                        onLongClick = { onAction(InventoryAction.AlternarItem(item.id)) },
                    )
                }
            }
        }

        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }

    confirmarExclusao?.let { alvo ->
        val quantidade = if (alvo == "selecionadas") state.selecionados.size else state.idsVisiveis.size
        AlertDialog(
            onDismissRequest = { confirmarExclusao = null },
            title = { Text("Excluir $quantidade carta(s)?") },
            text = { Text("Os itens saem do inventário. Esta ação não pode ser desfeita.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarExclusao = null
                    onAction(if (alvo == "selecionadas") InventoryAction.ExcluirSelecionados else InventoryAction.ExcluirTodasNaoIdentificadas)
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { confirmarExclusao = null }) { Text("Cancelar") } },
        )
    }
}

internal val itensDePrevia = listOf(
    InventoryCardListItem(
        id = "1", batchId = "b1", imagemUri = null, nome = "Gourgeist ex", numeroColecao = "041/086 • CRI",
        quantidade = 1, confianca = 96, indicador = IndicadorConfianca.ALTA, reviewStatus = ReviewStatus.AUTO_APPROVED,
        idioma = "Inglês", sku = "CRI-041",
    ),
    InventoryCardListItem(
        id = "2", batchId = "b1", imagemUri = null, nome = "Liepard", numeroColecao = "065/103 • DLR",
        quantidade = 2, confianca = 72, indicador = IndicadorConfianca.REVISAR, reviewStatus = ReviewStatus.NEEDS_REVIEW,
        idioma = "Português", sku = "DLR-065",
    ),
)

internal val estadoDePrevia = InventoryUiState(
    carregando = false,
    secoes = listOf(InventoryBatchSection(batchId = "b1", nomeLote = "Lote de sexta", itens = itensDePrevia)),
    totalCartas = 3,
    totalPendentesRevisao = 1,
    contagemPorAba = mapOf(InventoryTab.PRONTAS to 1, InventoryTab.REVISAR to 1, InventoryTab.TODAS to 2),
    filtros = InventoryFilters(tab = InventoryTab.TODAS),
    idsVisiveis = itensDePrevia.map { it.id },
)

@ThemePreviews
@Composable
private fun InventoryScreenPreview() {
    PokeScanTheme(dynamicColor = false) {
        InventoryScreen(
            state = estadoDePrevia,
            atualizacaoPrecos = PriceUpdateState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
            onOpenDetail = {},
            onOpenQuickReview = {},
            onOpenCatalog = {},
        )
    }
}
