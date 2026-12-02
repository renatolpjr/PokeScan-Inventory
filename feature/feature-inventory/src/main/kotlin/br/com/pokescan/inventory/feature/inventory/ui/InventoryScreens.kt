package br.com.pokescan.inventory.feature.inventory.ui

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

@Composable
fun InventoryRoute(
    onOpenDetail: (String) -> Unit,
    onOpenQuickReview: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InventoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.carregando) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Carregando inventário...")
        }
        return
    }

    if (state.secoes.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = state.mensagemVazia, style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Total de cartas: ${state.totalCartas}", style = MaterialTheme.typography.titleMedium)
                    Text("Pendentes de revisão: ${state.totalPendentesRevisao}")
                    if (state.totalPendentesRevisao > 0) {
                        Button(
                            onClick = onOpenQuickReview,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Iniciar revisão rápida")
                        }
                    }
                }
            }
        }

        state.secoes.forEach { secao ->
            item {
                Text(
                    text = secao.nomeLote,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(secao.itens, key = { it.id }) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = { onOpenDetail(item.id) })
                        .padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = item.imagemUri,
                            contentDescription = "Miniatura da carta ${item.nome}",
                            modifier = Modifier.size(72.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.nome, style = MaterialTheme.typography.titleSmall)
                            Text(item.numeroColecao.ifBlank { "Número/coleção não identificado" })
                            Text("Quantidade: ${item.quantidade}")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BadgeConfianca(item.indicador)
                                Text("${item.confianca}%")
                            }
                        }
                    }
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
    viewModel: CardDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmarExclusao by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.eventos.collect { mensagem ->
            snackbarHostState.showSnackbar(mensagem)
            if (mensagem == MENSAGEM_EXCLUIDA || mensagem == MENSAGEM_MESCLADA) {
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
            item { Text("Confiança do reconhecimento: ${state.confianca}%") }
            item { HorizontalDivider() }
            item { CampoTexto("Nome", state.nome, viewModel::atualizarNome) }
            item { CampoTexto("Coleção", state.colecao, viewModel::atualizarColecao) }
            item { CampoTexto("Número", state.numero, viewModel::atualizarNumero) }
            item { CampoTexto("Raridade", state.raridade, viewModel::atualizarRaridade) }
            item { CampoTexto("Idioma", state.idioma, viewModel::atualizarIdioma) }
            item { CampoTexto("Condição", state.condicao, viewModel::atualizarCondicao) }
            item { CampoTexto("Quantidade", state.quantidade, viewModel::atualizarQuantidade) }
            item { CampoTexto("SKU", state.sku, viewModel::atualizarSku) }
            item { CampoTexto("Preço", state.preco, viewModel::atualizarPreco) }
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

@Composable
fun QuickReviewRoute(
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: QuickReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.eventos.collect { mensagem -> snackbarHostState.showSnackbar(mensagem) }
    }

    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }) { padding ->
        if (state.carregando) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Carregando revisão rápida...")
            }
            return@Scaffold
        }

        if (state.finalizado) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Revisão finalizada", style = MaterialTheme.typography.headlineSmall)
                Text("Confirmadas: ${state.confirmados}")
                Text("Permaneceram pendentes: ${state.pulados}")
                Text("Total processado: ${state.total}")
            }
            return@Scaffold
        }

        val item = state.itemAtual
        if (item == null) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Sem itens pendentes para revisar")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "${state.indiceAtual + 1} de ${state.total}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            item {
                AsyncImage(
                    model = item.imagemUri,
                    contentDescription = "Imagem da carta em revisão ${item.nome}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                )
            }
            item {
                Text(item.nome, style = MaterialTheme.typography.titleLarge)
                Text(item.numeroColecao)
            }
            item {
                Text("Candidatos sugeridos", style = MaterialTheme.typography.titleMedium)
            }
            items(state.candidatos, key = { it.tcgdexId }) { candidato ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.confirmarCandidato(candidato) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AsyncImage(
                            model = candidato.imagemUrl,
                            contentDescription = "Imagem do candidato ${candidato.nome}",
                            modifier = Modifier.size(64.dp),
                        )
                        Column {
                            Text(candidato.nome, fontWeight = FontWeight.SemiBold)
                            Text(candidato.numeroColecao)
                            candidato.raridade?.let { Text(it) }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            onOpenDetail(item.id)
                            viewModel.rejeitarTodosEEditarManual()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Rejeitar e editar")
                    }
                    OutlinedButton(
                        onClick = viewModel::pular,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Pular")
                    }
                }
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
