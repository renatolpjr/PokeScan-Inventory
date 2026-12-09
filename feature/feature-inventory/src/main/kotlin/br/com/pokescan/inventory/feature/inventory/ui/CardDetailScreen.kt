package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import br.com.pokescan.inventory.core.designsystem.LoadingState
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import br.com.pokescan.inventory.core.designsystem.ObserveAsEvents
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.core.designsystem.ThemePreviews
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState

@Composable
fun CardDetailRoute(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCatalog: () -> Unit = {},
    /** Reprocessada: abre o item novo no lugar deste (id, mensagem do resultado). */
    onReprocessed: (String, String) -> Unit = { _, _ -> onDeleted() },
    viewModel: CardDetailViewModel = hiltViewModel(),
    priceViewModel: CardPriceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val precoMercado by priceViewModel.uiState.collectAsStateWithLifecycle()
    val atualizacaoEmLote by priceViewModel.atualizacaoEmLote.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserveAsEvents(priceViewModel.aplicado) { valor ->
        if (valor != null) {
            viewModel.aplicarPrecoDeMercado()
        } else {
            snackbarHostState.showSnackbar("Sem preço do MYP Cards para preencher o preço de venda.")
        }
    }

    ObserveAsEvents(viewModel.eventos) { evento ->
        if (evento is InventoryEvent.CartaRevisada) {
            // Revisada: volta na hora (sem esperar o snackbar sumir); o status já muda na lista.
            onBack()
            return@ObserveAsEvents
        }
        if (evento is InventoryEvent.FotoGirada) {
            // Foto girada: oferece reconhecer de novo com a foto na posição certa.
            val resposta = snackbarHostState.showSnackbar(
                message = evento.mensagem,
                actionLabel = ACAO_REPROCESSAR,
                duration = SnackbarDuration.Long,
            )
            if (resposta == SnackbarResult.ActionPerformed) viewModel.onAction(CardDetailAction.Reprocessar)
            return@ObserveAsEvents
        }
        if (evento is InventoryEvent.CartaReprocessada) {
            // Reprocessada: fica na edição, agora com o item novo (o snackbar aparece na tela nova).
            onReprocessed(evento.novoItemId, evento.mensagem)
            return@ObserveAsEvents
        }
        snackbarHostState.showSnackbar(evento.mensagem)
        // Excluída ou somada a outro item: volta para a lista.
        if (evento is InventoryEvent.CartaRemovida) onDeleted()
    }

    CardDetailScreen(
        state = state,
        precoMercado = precoMercado,
        atualizacaoEmLote = atualizacaoEmLote,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
        onAtualizarPrecoMercado = priceViewModel::atualizar,
        onBack = onBack,
        onOpenCatalog = onOpenCatalog,
        modifier = modifier,
    )
}

/** Detalhe/edição da carta sem ViewModel (prévias e testes de UI). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardDetailScreen(
    state: CardDetailUiState,
    precoMercado: CardPriceUiState,
    atualizacaoEmLote: PriceUpdateState,
    snackbarHostState: SnackbarHostState,
    onAction: (CardDetailAction) -> Unit,
    onAtualizarPrecoMercado: () -> Unit,
    onBack: () -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmarExclusao by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    // "Excadrill (079/071)"; o campo Nome abaixo continua só o nome.
                    val titulo = ItemNames.displayName(state.nome, state.numero).ifBlank { "Detalhe da carta" }
                    Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { padding ->
        if (state.carregando) {
            LoadingState("Carregando detalhe...", Modifier.padding(padding))
            return@Scaffold
        }

        // As opções aparecem acima de "Dados da carta", longe do campo do número: rola até elas.
        val listState = rememberLazyListState()
        LaunchedEffect(state.opcoesCarta) {
            if (state.opcoesCarta.isNotEmpty()) {
                val indice = 2 + (if (state.sugestao != null) 1 else 0) + (if (state.identidade != null) 1 else 0)
                listState.animateScrollToItem(indice)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Teclado aberto: a lista encolhe e o campo em edição continua visível.
                .imePadding(),
            contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.xs, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            item {
                FotoComAmpliar(
                    model = state.imagemUri,
                    descricao = "Imagem ampliada da carta ${state.nome}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    imagemModifier = Modifier.padding(Spacing.m),
                    // Só a foto tirada/importada é girada no arquivo (a imagem da TCGdex não).
                    onSalvarGiro = if (state.temFoto) { graus -> onAction(CardDetailAction.GirarFoto(graus)) } else null,
                )
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (state.reviewStatus == ReviewStatus.CONFIRMED) {
                            BadgeConfianca(IndicadorConfianca.REVISADA)
                        }
                        Text(
                            "Confiança do reconhecimento: ${state.confianca}%",
                            style = MaterialTheme.typography.bodyMedium.tabular,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AnimatedVisibility(visible = state.reprocessando) {
                            Text(
                                "Reprocessando a foto… o resultado aparece em instantes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (state.temFoto) {
                        BotaoReprocessar(reprocessando = state.reprocessando, onClick = { onAction(CardDetailAction.Reprocessar) })
                    }
                }
            }
            state.sugestao?.let { sugestao ->
                item {
                    // Aqui já é a tela de edição: o botão "Editar manualmente" seria redundante.
                    SugestaoCard(sugestao = sugestao, onOpenCatalog = onOpenCatalog, onEdit = null)
                }
            }
            state.identidade?.let { identidade -> item { IdentidadeCard(identidade, state.fonteDados) } }
            // Mais de uma carta com o número digitado: escolha em carrossel, logo acima de "Dados da carta".
            if (state.opcoesCarta.isNotEmpty()) {
                item(key = ESCOLHA_DE_CARTA_TAG) {
                    EscolhaDeCartaCard(
                        opcoes = state.opcoesCarta,
                        onEscolher = { onAction(CardDetailAction.EscolherCarta(it)) },
                        onDispensar = { onAction(CardDetailAction.DescartarOpcoesCarta) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            item {
                SectionHeader(
                    title = "Dados da carta",
                    icon = Icons.Outlined.Edit,
                    modifier = Modifier.padding(top = Spacing.s),
                )
            }
            item {
                CampoTexto(
                    label = "Nome da carta",
                    value = state.nome,
                    supportingText = state.nomeOriginal?.let { "Nome impresso: $it" },
                    // "Excadrill (079/071)": a numeração aparece no campo (e acompanha o Número,
                    // inclusive depois do preenchimento automático), mas só o nome é editado e gravado.
                    sufixo = sufixoNumeracao(state.nome, state.numero),
                    testTag = CAMPO_NOME_TAG,
                ) { onAction(CardDetailAction.AtualizarNome(it)) }
            }
            item {
                CampoColecao(
                    valor = state.colecao,
                    sugestoes = state.sugestoesColecao,
                    onValueChange = { onAction(CardDetailAction.AtualizarColecao(it)) },
                    onEscolher = { onAction(CardDetailAction.EscolherColecao(it)) },
                    onFechar = { onAction(CardDetailAction.FecharSugestoesColecao) },
                )
            }
            item {
                CampoNumero(
                    valor = state.numero,
                    buscando = state.buscandoCarta,
                    aviso = state.avisoBusca,
                    onValueChange = { onAction(CardDetailAction.AtualizarNumero(it)) },
                )
            }
            item { CampoTexto("Raridade", state.raridade) { onAction(CardDetailAction.AtualizarRaridade(it)) } }
            item { CampoTexto("Idioma", state.idioma) { onAction(CardDetailAction.AtualizarIdioma(it)) } }
            item { CampoTexto("Condição", state.condicao) { onAction(CardDetailAction.AtualizarCondicao(it)) } }
            item { CampoTexto("Quantidade", state.quantidade) { onAction(CardDetailAction.AtualizarQuantidade(it)) } }
            item { CampoTexto("SKU", state.sku) { onAction(CardDetailAction.AtualizarSku(it)) } }
            item {
                Column {
                    CampoTexto("Preço de venda", state.preco) { onAction(CardDetailAction.AtualizarPreco(it)) }
                    if (state.precoDoMercado) {
                        Text(
                            "Preenchido pelo MYP Cards (acompanha as atualizações de preço). " +
                                "Se você digitar outro valor, ele passa a ser fixo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { PrecoMercadoCard(precoMercado, onAtualizarPrecoMercado, atualizacaoEmLote) }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.s),
                ) {
                    Button(
                        onClick = { onAction(CardDetailAction.Salvar) },
                        enabled = state.podeSalvar,
                        modifier = Modifier.weight(1f),
                    ) { Text("Salvar") }
                    OutlinedButton(
                        onClick = { onAction(CardDetailAction.MarcarRevisado) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Marcar revisado") }
                }
            }
            item {
                TextButton(
                    onClick = { confirmarExclusao = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.podeExcluir,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.s))
                    Text("Excluir carta")
                }
            }
        }
    }

    state.substituicao?.let { pendente ->
        AlertDialog(
            onDismissRequest = { onAction(CardDetailAction.ResponderSubstituicao(substituir = false)) },
            title = { Text("Usar os dados do catálogo?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("A carta ${pendente.carta.fullNumber} trocaria o que você digitou:")
                    pendente.trocas.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = {
                TextButton(onClick = { onAction(CardDetailAction.ResponderSubstituicao(substituir = true)) }) { Text("Substituir") }
            },
            dismissButton = {
                TextButton(onClick = { onAction(CardDetailAction.ResponderSubstituicao(substituir = false)) }) { Text("Manter o meu") }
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
                    onAction(CardDetailAction.Excluir)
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

@ThemePreviews
@Composable
private fun CardDetailScreenPreview() {
    PokeScanTheme(dynamicColor = false) {
        CardDetailScreen(
            state = CardDetailUiState(
                carregando = false,
                itemId = "1",
                nome = "Gourgeist ex",
                colecao = "Crimson Haze",
                numero = "041/086",
                raridade = "Double Rare",
                idioma = "Inglês",
                sku = "CRI-041",
                preco = "12,50",
                confianca = 96,
                podeExcluir = true,
                temFoto = true,
            ),
            precoMercado = CardPriceUiState(),
            atualizacaoEmLote = PriceUpdateState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
            onAtualizarPrecoMercado = {},
            onBack = {},
            onOpenCatalog = {},
        )
    }
}

/**
 * Numeração mostrada no fim do campo Nome ("(079/071)"), seguindo a regra Nome + numeração de
 * [ItemNames.displayName]. Nada se o número estiver vazio ou se o nome já terminar com ele.
 */
internal fun sufixoNumeracao(nome: String, numero: String): String? {
    val n = numero.trim()
    if (n.isEmpty() || nome.trim().endsWith("($n)")) return null
    return "($n)"
}

internal const val CAMPO_NOME_TAG = "campo_nome"
