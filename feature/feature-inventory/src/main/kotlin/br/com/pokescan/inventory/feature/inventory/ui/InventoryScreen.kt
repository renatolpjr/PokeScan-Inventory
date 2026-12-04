package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import br.com.pokescan.inventory.core.designsystem.EmptyState
import br.com.pokescan.inventory.core.designsystem.LoadingState
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
        LoadingState("Carregando inventário...", modifier)
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            item(key = "resumo") {
                ResumoInventario(state = state, onOpenQuickReview = onOpenQuickReview)
            }
            if (atualizacaoPrecos.running) {
                item(key = "progresso-precos") {
                    SectionCard(modifier = Modifier.animateItem()) {
                        PriceUpdateBanner(atualizacaoPrecos, Modifier.padding(Spacing.l))
                    }
                }
            }

            stickyHeader(key = "filtros") {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(top = Spacing.xs, bottom = Spacing.s),
                        verticalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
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
                item(key = "nao-identificadas") {
                    SectionCard(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.animateItem(),
                    ) {
                        Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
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
                item(key = "vazio") {
                    EmptyState(
                        title = state.mensagemVazia,
                        icon = Icons.Outlined.Inventory2,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            state.secoes.forEach { secao ->
                if (secao.nomeLote.isNotEmpty()) {
                    item(key = "header:${secao.batchId}") {
                        Text(
                            text = "${secao.nomeLote} (${secao.itens.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .animateItem()
                                .padding(top = Spacing.m, start = Spacing.xs),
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
                        // Entrada/saída e reordenação suaves (filtros, exclusões, reconhecimento).
                        modifier = Modifier.animateItem(),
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

/** Resumo no topo: total de cartas, pendências e o atalho para a revisão rápida. */
@Composable
private fun ResumoInventario(state: InventoryUiState, onOpenQuickReview: () -> Unit) {
    SectionCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${state.totalCartas} cartas",
                    style = MaterialTheme.typography.headlineSmall.tabular,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    "${state.totalPendentesRevisao} pendentes de revisão",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
            AnimatedVisibility(
                visible = state.totalPendentesRevisao > 0,
                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                exit = fadeOut() + scaleOut(targetScale = 0.9f),
            ) {
                Button(onClick = onOpenQuickReview) { Text("Revisão rápida") }
            }
        }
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
