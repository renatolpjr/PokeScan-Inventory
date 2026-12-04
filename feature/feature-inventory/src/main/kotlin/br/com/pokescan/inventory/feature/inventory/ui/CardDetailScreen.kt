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

    ObserveAsEvents(priceViewModel.aplicado) { valor ->
        if (valor != null) {
            viewModel.aplicarPrecoDeMercado()
        } else {
            snackbarHostState.showSnackbar("Sem preço do MYP Cards para preencher o preço de venda.")
        }
    }

    ObserveAsEvents(viewModel.eventos) { evento ->
        snackbarHostState.showSnackbar(evento.mensagem)
        // Excluída, somada a outro item ou substituída pelo reprocessamento: volta para a lista.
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
                        BotaoReprocessar(reprocessando = state.reprocessando, onClick = { onAction(CardDetailAction.Reprocessar) })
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
            item { CampoTexto("Nome da carta", state.nome) { onAction(CardDetailAction.AtualizarNome(it)) } }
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
                        )
                    }
                }
            }
            item { PrecoMercadoCard(precoMercado, onAtualizarPrecoMercado, atualizacaoEmLote) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
            onEscolher = { onAction(CardDetailAction.EscolherCarta(it)) },
            onCancelar = { onAction(CardDetailAction.DescartarOpcoesCarta) },
        )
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
