package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.StatusPill
import br.com.pokescan.inventory.core.designsystem.tabular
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.ui.text.style.TextOverflow
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.core.model.Condition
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import coil3.compose.AsyncImage


@Composable
internal fun InventoryTabs(state: InventoryUiState, onSelect: (InventoryTab) -> Unit) {
    val tabs = InventoryTab.entries
    ScrollableTabRow(
        selectedTabIndex = tabs.indexOf(state.filtros.tab),
        edgePadding = 0.dp,
        containerColor = Color.Transparent,
        divider = {},
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = tab == state.filtros.tab,
                onClick = { onSelect(tab) },
                text = { Text("${tab.label} (${state.contagemPorAba[tab] ?: 0})") },
            )
        }
    }
}

@Composable
internal fun FilterBar(
    state: InventoryUiState,
    onSearch: (String) -> Unit,
    onLanguage: (String?) -> Unit,
    onCollection: (String?) -> Unit,
    onGrouping: (InventoryGrouping) -> Unit,
    onClear: () -> Unit,
    onSelectMode: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.filtros.busca,
                onValueChange = onSearch,
                modifier = Modifier.weight(1f),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Nome, número ou SKU") },
                shape = MaterialTheme.shapes.extraLarge,
            )
            IconButton(onClick = onSelectMode) {
                Icon(Icons.Filled.Checklist, contentDescription = "Selecionar cartas")
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DropdownChip(
                label = state.filtros.idioma ?: "Idioma",
                active = state.filtros.idioma != null,
                options = listOf<String?>(null) + state.idiomasDisponiveis,
                optionLabel = { it ?: "Todos os idiomas" },
                onSelect = onLanguage,
            )
            DropdownChip(
                label = state.filtros.colecao ?: "Coleção",
                active = state.filtros.colecao != null,
                options = listOf<String?>(null) + state.colecoesDisponiveis,
                optionLabel = { it ?: "Todas as coleções" },
                onSelect = onCollection,
            )
            DropdownChip(
                label = "Agrupar: ${state.filtros.agrupamento.label}",
                active = false,
                options = InventoryGrouping.entries.toList(),
                optionLabel = { it.label },
                onSelect = onGrouping,
            )
            if (state.filtros.idioma != null || state.filtros.colecao != null || state.filtros.busca.isNotBlank()) {
                AssistChip(onClick = onClear, label = { Text("Limpar filtros") })
            }
        }
    }
}

@Composable
internal fun <T> DropdownChip(
    label: String,
    active: Boolean,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active,
            onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
internal fun SelectionBar(
    state: InventoryUiState,
    onSelectAll: () -> Unit,
    onClose: () -> Unit,
    onMarkReviewed: () -> Unit,
    onReprocess: () -> Unit,
    onCondition: (Condition) -> Unit,
    onDelete: () -> Unit,
) {
    var conditionMenu by remember { mutableStateOf(false) }
    val enabled = state.selecionados.isNotEmpty() && !state.processando
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Sair da seleção") }
                Text("${state.selecionados.size} selecionada(s)", modifier = Modifier.weight(1f))
                TextButton(onClick = onSelectAll) {
                    val all = state.idsVisiveis.isNotEmpty() && state.selecionados.containsAll(state.idsVisiveis)
                    Text(if (all) "Desmarcar todas" else "Selecionar todas")
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = onMarkReviewed, enabled = enabled, label = { Text("Marcar revisadas") },
                    leadingIcon = { Icon(Icons.Filled.DoneAll, contentDescription = null) })
                Box {
                    AssistChip(onClick = { conditionMenu = true }, enabled = enabled, label = { Text("Condição") },
                        leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) })
                    DropdownMenu(expanded = conditionMenu, onDismissRequest = { conditionMenu = false }) {
                        Condition.entries.forEach { condition ->
                            DropdownMenuItem(
                                text = { Text(condition.name) },
                                onClick = {
                                    conditionMenu = false
                                    onCondition(condition)
                                },
                            )
                        }
                    }
                }
                AssistChip(onClick = onReprocess, enabled = enabled, label = { Text("Reprocessar") },
                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) })
                AssistChip(onClick = onDelete, enabled = enabled, label = { Text("Excluir") },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) })
            }
        }
    }
}

/** O motivo de a carta não ter sido identificada e o que fazer, com o botão da ação sugerida. */
@Composable
internal fun SugestaoCard(
    sugestao: SugestaoReconhecimento,
    onOpenCatalog: () -> Unit,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    quantidade: Int? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                sugestao.titulo + (quantidade?.let { " ($it)" } ?: ""),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(sugestao.texto, style = MaterialTheme.typography.bodySmall)
            when (sugestao.acao) {
                AcaoSugerida.ABRIR_CATALOGO -> TextButton(onClick = onOpenCatalog) { Text(sugestao.acao.rotulo) }
                AcaoSugerida.EDITAR_MANUALMENTE -> if (onEdit != null) {
                    TextButton(onClick = onEdit) { Text(sugestao.acao.rotulo) }
                }
                null -> Unit
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InventoryItemRow(
    item: InventoryCardListItem,
    selecionando: Boolean,
    selecionado: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fundo by animateColorAsState(
        if (selecionado) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "fundo-item",
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = fundo),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(visible = selecionando) {
                Checkbox(checked = selecionado, onCheckedChange = { onClick() })
            }
            // Miniatura na proporção da carta (63×88), com cantos suaves e fundo enquanto carrega.
            AsyncImage(
                model = item.imagemUri,
                contentDescription = "Miniatura da carta ${item.nome}",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(52.dp)
                    .aspectRatio(63f / 88f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.nome, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.numeroColecao.ifBlank { "Número/coleção não identificado" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgeConfianca(item.indicador)
                    Text(
                        "${item.confianca}% · ${item.idioma} · ×${item.quantidade}",
                        style = MaterialTheme.typography.labelMedium.tabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.sugestao?.let { sugestao ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            sugestao.titulo,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Numeração completa, sigla e coleção oficiais (catálogo da TCGdex). */
@Composable
internal fun IdentidadeCard(identidade: CardIdentity, fonteDados: String? = null) {
    SectionCard {
        Column(modifier = Modifier.fillMaxWidth().padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                ItemIdentidade("Número", identidade.fullNumber, Modifier.weight(1f))
                ItemIdentidade("Sigla", identidade.setCode, Modifier.weight(1f))
                ItemIdentidade("Coleção", identidade.setName, Modifier.weight(2f))
            }
            fonteDados?.let {
                Text(
                    "Dados da carta: $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ItemIdentidade(rotulo: String, valor: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(rotulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor ?: "—", style = MaterialTheme.typography.titleSmall)
    }
}

/**
 * Carrossel: a carta atual no centro e as vizinhas menores nas laterais (toque ou deslize para
 * navegar). Embaixo, as candidatas do catálogo — um toque confirma.
 */
@Composable
internal fun ReviewCarousel(
    state: QuickReviewUiState,
    modifier: Modifier,
    onPage: (Int) -> Unit,
    onConfirm: (CandidatoRapidoUi) -> Unit,
    onEdit: (String) -> Unit,
    onNext: () -> Unit,
    onDelete: () -> Unit,
    onOpenCatalog: () -> Unit,
    onReprocess: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = state.posicaoFila) { state.fila.size }
    var confirmarExclusao by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Usuário deslizou -> ViewModel; ViewModel mudou (item resolvido) -> carrossel.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> onPage(page) }
    }
    LaunchedEffect(state.posicaoFila, state.fila.size) {
        if (state.posicaoFila in 0 until state.fila.size && pagerState.currentPage != state.posicaoFila) {
            pagerState.animateScrollToPage(state.posicaoFila)
        }
    }

    val atual = state.itemAtual
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${state.posicaoFila + 1} de ${state.fila.size} pendentes",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = "✓ ${state.confirmados}",
                containerColor = PokeScanTheme.statusColors.successContainer,
                contentColor = PokeScanTheme.statusColors.onSuccessContainer,
                showDot = false,
            )
            // Lixeira no topo, longe dos botões de ação lá embaixo (evita toque acidental).
            if (atual != null) {
                BotaoReprocessar(reprocessando = false, onClick = onReprocess, modifier = Modifier.padding(start = 4.dp))
                IconButton(onClick = { confirmarExclusao = true }, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Excluir esta carta",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        if (state.fila.isNotEmpty()) {
            val progresso by animateFloatAsState(
                (state.posicaoFila + 1).toFloat() / state.fila.size,
                label = "progresso-revisao",
            )
            LinearProgressIndicator(
                progress = { progresso },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.l),
            )
        }

        if (confirmarExclusao && atual != null) {
            AlertDialog(
                onDismissRequest = { confirmarExclusao = false },
                title = { Text("Excluir esta carta?") },
                text = { Text("\"${atual.nome}\" será apagada do inventário. Não dá para desfazer.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmarExclusao = false
                        onDelete()
                    }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmarExclusao = false }) { Text("Cancelar") }
                },
            )
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 72.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth().height(320.dp),
            key = { page -> state.fila[page].id },
        ) { page ->
            val item = state.fila[page]
            val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
            val scale = 1f - 0.18f * offset.coerceIn(0f, 1f)
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.45f * offset.coerceIn(0f, 1f)
                    }
                    .clickable { scope.launch { pagerState.animateScrollToPage(page) } },
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AsyncImage(
                        model = item.imagemUri,
                        contentDescription = "Foto da carta ${item.nome}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        shape = CircleShape,
                        modifier = Modifier.padding(Spacing.s),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BadgeConfianca(item.indicador)
                            Text(
                                "${item.confianca}%",
                                style = MaterialTheme.typography.labelLarge.tabular,
                                modifier = Modifier.padding(end = Spacing.s),
                            )
                        }
                    }
                }
            }
        }

        if (atual != null) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(atual.nome, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(atual.numeroColecao.ifBlank { "Sem número/coleção" }, style = MaterialTheme.typography.bodyMedium)
            }
            atual.sugestao?.let { sugestao ->
                SugestaoCard(
                    sugestao = sugestao,
                    onOpenCatalog = onOpenCatalog,
                    onEdit = { onEdit(atual.id) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Text(
                if (state.candidatos.isEmpty()) "Nenhuma candidata — edite manualmente" else "Toque na carta certa para confirmar",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(state.candidatos, key = { it.tcgdexId }) { candidato ->
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .width(120.dp)
                            .clip(MaterialTheme.shapes.large)
                            .clickable { onConfirm(candidato) },
                    ) {
                        Column(modifier = Modifier.padding(Spacing.s), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AsyncImage(
                                model = candidato.imagemUrl,
                                contentDescription = "Candidata ${candidato.nome}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(63f / 88f)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                            Text(candidato.nome, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(candidato.numeroColecao.ifBlank { null }, candidato.colecao).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                OutlinedButton(onClick = { onEdit(atual.id) }, modifier = Modifier.weight(1f)) { Text("Nenhuma — editar") }
                Button(
                    onClick = onNext,
                    enabled = state.posicaoFila + 1 < state.fila.size,
                    modifier = Modifier.weight(1f),
                ) { Text("Próxima ›") }
            }
        }
    }
}

@Composable
internal fun BadgeConfianca(indicador: IndicadorConfianca) {
    val status = PokeScanTheme.statusColors
    val (texto, fundo, cor) = when (indicador) {
        IndicadorConfianca.ALTA -> Triple("Alta", status.successContainer, status.onSuccessContainer)
        IndicadorConfianca.REVISAR -> Triple("Revisar", status.warningContainer, status.onWarningContainer)
        IndicadorConfianca.BAIXA -> Triple(
            "Baixa",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    StatusPill(text = texto, containerColor = fundo, contentColor = cor)
}

@Composable
internal fun CampoTexto(
    label: String,
    value: String,
    supportingText: String? = null,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
    )
    Spacer(modifier = Modifier.height(4.dp))
}
