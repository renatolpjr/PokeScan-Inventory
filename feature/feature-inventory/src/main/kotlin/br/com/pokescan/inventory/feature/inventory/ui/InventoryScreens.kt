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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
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
    var confirmarExclusao by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.eventos.collect { snackbarHostState.showSnackbar(it) }
    }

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
                        InventoryTabs(state, onSelect = viewModel::selecionarAba)
                        if (state.selecionando) {
                            SelectionBar(
                                state = state,
                                onSelectAll = viewModel::selecionarTodosVisiveis,
                                onClose = viewModel::limparSelecao,
                                onMarkReviewed = viewModel::marcarSelecionadosRevisados,
                                onReprocess = viewModel::reprocessarSelecionados,
                                onCondition = viewModel::alterarCondicaoSelecionados,
                                onDelete = { confirmarExclusao = "selecionadas" },
                            )
                        } else {
                            FilterBar(
                                state = state,
                                onSearch = viewModel::buscar,
                                onLanguage = viewModel::filtrarIdioma,
                                onCollection = viewModel::filtrarColecao,
                                onGrouping = viewModel::agrupar,
                                onClear = viewModel::limparFiltros,
                                onSelectMode = viewModel::alternarModoSelecao,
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
                                Button(onClick = viewModel::reprocessarTodasNaoIdentificadas, enabled = !state.processando) {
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
                            if (state.selecionando) viewModel.alternarItem(item.id) else onOpenDetail(item.id)
                        },
                        onLongClick = { viewModel.alternarItem(item.id) },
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
                    if (alvo == "selecionadas") viewModel.excluirSelecionados() else viewModel.excluirTodasNaoIdentificadas()
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { confirmarExclusao = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun InventoryTabs(state: InventoryUiState, onSelect: (InventoryTab) -> Unit) {
    val tabs = InventoryTab.entries
    ScrollableTabRow(
        selectedTabIndex = tabs.indexOf(state.filtros.tab),
        edgePadding = 0.dp,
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
private fun FilterBar(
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
private fun <T> DropdownChip(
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
private fun SelectionBar(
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
private fun SugestaoCard(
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
private fun InventoryItemRow(
    item: InventoryCardListItem,
    selecionando: Boolean,
    selecionado: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = if (selecionado) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecionando) {
                Checkbox(checked = selecionado, onCheckedChange = { onClick() })
            }
            AsyncImage(
                model = item.imagemUri,
                contentDescription = "Miniatura da carta ${item.nome}",
                modifier = Modifier.size(64.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.nome, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.numeroColecao.ifBlank { "Número/coleção não identificado" },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgeConfianca(item.indicador)
                    Text("${item.confianca}% · ${item.idioma} · ×${item.quantidade}", style = MaterialTheme.typography.bodySmall)
                }
                item.sugestao?.let { sugestao ->
                    Text(
                        "⚠ ${sugestao.titulo}",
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

@Composable
fun CardDetailRoute(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCatalog: () -> Unit = {},
    viewModel: CardDetailViewModel = hiltViewModel(),
    priceViewModel: CardPriceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val precoMercado by priceViewModel.uiState.collectAsStateWithLifecycle()
    val atualizacaoEmLote by priceViewModel.atualizacaoEmLote.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmarExclusao by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        priceViewModel.aplicado.collect { valor ->
            if (valor != null) {
                viewModel.aplicarPrecoDeMercado()
            } else {
                snackbarHostState.showSnackbar("Sem preço do MYP Cards para preencher o preço de venda.")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.eventos.collect { mensagem ->
            snackbarHostState.showSnackbar(mensagem)
            // Reprocessada: o item antigo foi substituído pelo novo reconhecimento.
            if (mensagem == MENSAGEM_EXCLUIDA || mensagem == MENSAGEM_MESCLADA || mensagem.startsWith(MENSAGEM_REPROCESSADA)) {
                onDeleted()
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }) { padding ->
        if (state.carregando) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Carregando detalhe...")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                AsyncImage(
                    model = state.imagemUri,
                    contentDescription = "Imagem ampliada da carta ${state.nome}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Confiança do reconhecimento: ${state.confianca}%", modifier = Modifier.weight(1f))
                    if (state.temFoto) {
                        BotaoReprocessar(reprocessando = state.reprocessando, onClick = viewModel::reprocessar)
                    }
                }
                if (state.reprocessando) {
                    Text("Reprocessando a foto… o resultado aparece em instantes.", style = MaterialTheme.typography.bodySmall)
                }
            }
            state.sugestao?.let { sugestao ->
                item {
                    // Aqui já é a tela de edição: o botão "Editar manualmente" seria redundante.
                    SugestaoCard(sugestao = sugestao, onOpenCatalog = onOpenCatalog, onEdit = null)
                }
            }
            state.identidade?.let { identidade -> item { IdentidadeCard(identidade, state.fonteDados) } }
            item { HorizontalDivider() }
            item { CampoTexto("Nome da carta", state.nome, viewModel::atualizarNome) }
            item {
                CampoColecao(
                    valor = state.colecao,
                    sugestoes = state.sugestoesColecao,
                    onValueChange = viewModel::atualizarColecao,
                    onEscolher = viewModel::escolherColecao,
                    onFechar = viewModel::fecharSugestoesColecao,
                )
            }
            item {
                CampoNumero(
                    valor = state.numero,
                    buscando = state.buscandoCarta,
                    aviso = state.avisoBusca,
                    onValueChange = viewModel::atualizarNumero,
                )
            }
            item { CampoTexto("Raridade", state.raridade, viewModel::atualizarRaridade) }
            item { CampoTexto("Idioma", state.idioma, viewModel::atualizarIdioma) }
            item { CampoTexto("Condição", state.condicao, viewModel::atualizarCondicao) }
            item { CampoTexto("Quantidade", state.quantidade, viewModel::atualizarQuantidade) }
            item { CampoTexto("SKU", state.sku, viewModel::atualizarSku) }
            item {
                Column {
                    CampoTexto("Preço de venda", state.preco, viewModel::atualizarPreco)
                    if (state.precoDoMercado) {
                        Text(
                            "Preenchido pelo MYP Cards (acompanha as atualizações de preço). " +
                                "Se você digitar outro valor, ele passa a ser fixo.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            item { PrecoMercadoCard(precoMercado, priceViewModel::atualizar, atualizacaoEmLote) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = viewModel::salvarEdicao,
                        enabled = state.podeSalvar,
                        modifier = Modifier.weight(1f),
                    ) { Text("Salvar") }
                    OutlinedButton(
                        onClick = viewModel::marcarRevisado,
                        modifier = Modifier.weight(1f),
                    ) { Text("Marcar revisado") }
                }
            }
            item {
                OutlinedButton(
                    onClick = { confirmarExclusao = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.podeExcluir,
                ) {
                    Text("Excluir carta")
                }
            }
            item {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Voltar") }
            }
        }
    }

    if (state.opcoesCarta.isNotEmpty()) {
        EscolherCartaDialog(
            opcoes = state.opcoesCarta,
            onEscolher = viewModel::escolherCarta,
            onCancelar = viewModel::descartarOpcoesCarta,
        )
    }

    state.substituicao?.let { pendente ->
        AlertDialog(
            onDismissRequest = { viewModel.responderSubstituicao(substituir = false) },
            title = { Text("Usar os dados do catálogo?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("A carta ${pendente.carta.fullNumber} trocaria o que você digitou:")
                    pendente.trocas.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.responderSubstituicao(substituir = true) }) { Text("Substituir") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.responderSubstituicao(substituir = false) }) { Text("Manter o meu") }
            },
        )
    }

    if (confirmarExclusao) {
        AlertDialog(
            onDismissRequest = { confirmarExclusao = false },
            title = { Text("Excluir carta") },
            text = { Text("Tem certeza que deseja excluir esta carta? Esta ação não pode ser desfeita.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarExclusao = false
                    viewModel.excluirCarta()
                }) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmarExclusao = false }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

/** Numeração completa, sigla e coleção oficiais (catálogo da TCGdex). */
@Composable
private fun IdentidadeCard(identidade: CardIdentity, fonteDados: String? = null) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ItemIdentidade("Número", identidade.fullNumber, Modifier.weight(1f))
                ItemIdentidade("Sigla", identidade.setCode, Modifier.weight(1f))
                ItemIdentidade("Coleção", identidade.setName, Modifier.weight(2f))
            }
            fonteDados?.let {
                Text("Dados da carta: $it", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ItemIdentidade(rotulo: String, valor: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(rotulo, style = MaterialTheme.typography.labelMedium)
        Text(valor ?: "—", style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun QuickReviewRoute(
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenCatalog: () -> Unit = {},
    viewModel: QuickReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.eventos.collect { mensagem -> snackbarHostState.showSnackbar(mensagem) }
    }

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
                onPage = viewModel::irPara,
                onConfirm = viewModel::confirmarCandidato,
                onEdit = { itemId ->
                    onOpenDetail(itemId)
                    viewModel.rejeitarTodosEEditarManual()
                },
                onNext = viewModel::pular,
                onDelete = viewModel::excluirAtual,
                onOpenCatalog = onOpenCatalog,
                onReprocess = viewModel::reprocessarAtual,
            )
        }
    }
}

/**
 * Carrossel: a carta atual no centro e as vizinhas menores nas laterais (toque ou deslize para
 * navegar). Embaixo, as candidatas do catálogo — um toque confirma.
 */
@Composable
private fun ReviewCarousel(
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
            Text("✓ ${state.confirmados}", style = MaterialTheme.typography.titleMedium)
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
                    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BadgeConfianca(item.indicador)
                            Text("${item.confianca}%", style = MaterialTheme.typography.labelLarge)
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
                    Card(modifier = Modifier.width(120.dp).clickable { onConfirm(candidato) }) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            AsyncImage(
                                model = candidato.imagemUrl,
                                contentDescription = "Candidata ${candidato.nome}",
                                modifier = Modifier.fillMaxWidth().aspectRatio(63f / 88f),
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
private fun BadgeConfianca(indicador: IndicadorConfianca) {
    val (texto, cor) = when (indicador) {
        IndicadorConfianca.ALTA -> "Alta" to MaterialTheme.colorScheme.primary
        IndicadorConfianca.REVISAR -> "Revisar" to MaterialTheme.colorScheme.tertiary
        IndicadorConfianca.BAIXA -> "Baixa" to MaterialTheme.colorScheme.error
    }
    Surface(
        color = cor.copy(alpha = 0.15f),
        modifier = Modifier.background(cor.copy(alpha = 0.15f)),
    ) {
        Text(
            text = texto,
            color = cor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun CampoTexto(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
    )
    Spacer(modifier = Modifier.height(4.dp))
}
