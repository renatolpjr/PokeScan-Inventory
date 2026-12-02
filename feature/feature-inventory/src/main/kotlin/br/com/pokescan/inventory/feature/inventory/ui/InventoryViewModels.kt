package br.com.pokescan.inventory.feature.inventory.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.ConfirmItemWithCandidateUseCase
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.GetInventoryItemByIdUseCase
import br.com.pokescan.inventory.domain.inventory.ListReviewCandidatesUseCase
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryBatchesUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ObservePendingReviewItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class InventoryViewModel @Inject constructor(
    observeInventoryBatchesUseCase: ObserveInventoryBatchesUseCase,
    observeInventoryItemsUseCase: ObserveInventoryItemsUseCase,
) : ViewModel() {

    val uiState: StateFlow<InventoryUiState> = combine(
        observeInventoryBatchesUseCase.execute(),
        observeInventoryItemsUseCase.execute(),
    ) { batches, items ->
        val batchNames = batches.associate { it.id to it.name }
        val sections = items
            .groupBy { it.batchId }
            .map { (batchId, groupedItems) ->
                InventoryBatchSection(
                    batchId = batchId,
                    nomeLote = batchNames[batchId] ?: "Lote $batchId",
                    itens = groupedItems
                        .sortedByDescending { it.createdAt }
                        .map { item -> item.toListItem() },
                )
            }
            .sortedByDescending { section -> section.itens.maxOfOrNull { it.confianca } ?: 0 }

        InventoryUiState(
            carregando = false,
            secoes = sections,
            totalCartas = items.sumOf { it.stock },
            totalPendentesRevisao = items.count { it.reviewStatus == ReviewStatus.NEEDS_REVIEW || it.reviewStatus == ReviewStatus.UNIDENTIFIED },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = InventoryUiState(),
    )
}

@HiltViewModel
class CardDetailViewModel @Inject constructor(
    private val getInventoryItemByIdUseCase: GetInventoryItemByIdUseCase,
    private val updateInventoryItemUseCase: UpdateInventoryItemUseCase,
    private val markItemReviewedUseCase: MarkItemReviewedUseCase,
    private val deleteInventoryItemUseCase: DeleteInventoryItemUseCase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val itemId: String = checkNotNull(savedStateHandle["itemId"])
    private var itemOriginal: ScannedCardItem? = null

    private val _uiState = MutableStateFlow(CardDetailUiState())
    val uiState = _uiState.asStateFlow()

    private val _eventos = MutableSharedFlow<String>()
    val eventos = _eventos.asSharedFlow()

    init {
        carregar()
    }

    fun atualizarNome(valor: String) = _uiState.update { it.copy(nome = valor, podeSalvar = true) }
    fun atualizarColecao(valor: String) = _uiState.update { it.copy(colecao = valor, podeSalvar = true) }
    fun atualizarNumero(valor: String) = _uiState.update { it.copy(numero = valor, podeSalvar = true) }
    fun atualizarRaridade(valor: String) = _uiState.update { it.copy(raridade = valor, podeSalvar = true) }
    fun atualizarIdioma(valor: String) = _uiState.update { it.copy(idioma = valor, podeSalvar = true) }
    fun atualizarCondicao(valor: String) = _uiState.update { it.copy(condicao = valor, podeSalvar = true) }
    fun atualizarQuantidade(valor: String) = _uiState.update { it.copy(quantidade = valor, podeSalvar = true) }
    fun atualizarSku(valor: String) = _uiState.update { it.copy(sku = valor, podeSalvar = true) }
    fun atualizarPreco(valor: String) = _uiState.update { it.copy(preco = valor, podeSalvar = true) }

    fun salvarEdicao() {
        val original = itemOriginal ?: return
        viewModelScope.launch {
            val estado = _uiState.value
            val quantidade = estado.quantidade.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val preco = parsePreco(estado.preco)
            if (estado.preco.isNotBlank() && preco == null) {
                _eventos.emit("Preço inválido: use o formato 12,50 ou 1.234,56")
                return@launch
            }
            val skuEditado = original.skuManuallyEdited || estado.sku.trim() != original.sku

            val atualizado = original.copy(
                name = estado.nome,
                expansion = estado.colecao.ifBlank { null },
                cardNumber = estado.numero.ifBlank { null },
                rarity = estado.raridade.ifBlank { null },
                language = estado.idioma,
                condition = runCatching { Condition.valueOf(estado.condicao) }.getOrDefault(Condition.NM),
                stock = quantidade,
                sku = estado.sku.trim(),
                skuManuallyEdited = skuEditado,
                price = preco,
            )
            val resultado = runCatching { updateInventoryItemUseCase.execute(atualizado) }
            resultado.onSuccess { idFinal ->
                if (idFinal != original.id) {
                    // SKU igual a outro item do lote: o estoque foi somado nele e este item deixou de existir.
                    _eventos.emit(MENSAGEM_MESCLADA)
                    return@launch
                }
                itemOriginal = atualizado
                _uiState.update { it.copy(podeSalvar = false) }
                _eventos.emit("Alterações salvas com sucesso")
            }.onFailure { erro ->
                if (erro is kotlinx.coroutines.CancellationException) throw erro
                _eventos.emit("Não foi possível salvar: ${erro.message ?: "erro desconhecido"}")
            }
        }
    }

    fun marcarRevisado() {
        viewModelScope.launch {
            markItemReviewedUseCase.execute(itemId)
            _uiState.update { it.copy(reviewStatus = ReviewStatus.CONFIRMED) }
            _eventos.emit("Carta marcada como revisada")
        }
    }

    fun excluirCarta() {
        viewModelScope.launch {
            deleteInventoryItemUseCase.execute(itemId)
            _eventos.emit(MENSAGEM_EXCLUIDA)
        }
    }

    private fun carregar() {
        viewModelScope.launch {
            val item = getInventoryItemByIdUseCase.execute(itemId)
            if (item == null) {
                _eventos.emit("Carta não encontrada")
                _uiState.update { it.copy(carregando = false) }
                return@launch
            }
            itemOriginal = item
            _uiState.update {
                it.copy(
                    carregando = false,
                    itemId = item.id,
                    imagemUri = item.localPhotoUri ?: item.tcgdexImageUrl,
                    nome = item.name,
                    colecao = item.expansion.orEmpty(),
                    numero = item.cardNumber.orEmpty(),
                    raridade = item.rarity.orEmpty(),
                    idioma = item.language,
                    condicao = item.condition.name,
                    quantidade = item.stock.toString(),
                    sku = item.sku,
                    preco = item.price?.toString().orEmpty(),
                    confianca = item.confidenceScore,
                    reviewStatus = item.reviewStatus,
                    podeExcluir = true,
                )
            }
        }
    }
}

@HiltViewModel
class QuickReviewViewModel @Inject constructor(
    private val observePendingReviewItemsUseCase: ObservePendingReviewItemsUseCase,
    private val listReviewCandidatesUseCase: ListReviewCandidatesUseCase,
    private val confirmItemWithCandidateUseCase: ConfirmItemWithCandidateUseCase,
    private val markItemReviewedUseCase: MarkItemReviewedUseCase,
    private val updateInventoryItemUseCase: UpdateInventoryItemUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickReviewUiState())
    val uiState = _uiState.asStateFlow()

    private val _eventos = MutableSharedFlow<String>()
    val eventos = _eventos.asSharedFlow()

    /** Fila atual de pendentes ainda não tratados nesta sessão (sempre refiltrada). */
    private var pendentes: List<ScannedCardItem> = emptyList()
    private val itensProcessados = mutableSetOf<String>()
    private var totalSessao: Int = 0

    /**
     * O item em revisão é rastreado pelo id, não pelo índice: a lista de pendentes muda a
     * cada emissão do Flow (itens confirmados saem dela), e um índice deslocado pulava cartas.
     */
    private var itemAtualId: String? = null

    init {
        viewModelScope.launch {
            observePendingReviewItemsUseCase.execute().collect { items ->
                pendentes = items.filterNot { itensProcessados.contains(it.id) }
                totalSessao = maxOf(totalSessao, itensProcessados.size + pendentes.size)
                val atualAindaPendente = pendentes.any { it.id == itemAtualId }
                if (!atualAindaPendente) {
                    itemAtualId = pendentes.firstOrNull()?.id
                }
                _uiState.update { it.copy(carregando = false, total = totalSessao) }
                carregarItemAtual()
            }
        }
    }

    fun confirmarCandidato(candidato: CandidatoRapidoUi) {
        val item = itemAtual() ?: return
        viewModelScope.launch {
            val resultado = runCatching {
                confirmItemWithCandidateUseCase.execute(
                    item = item,
                    candidate = ReviewCandidateOption(
                        tcgdexId = candidato.tcgdexId,
                        nome = candidato.nome,
                        numero = candidato.numeroColecao.ifBlank { null },
                        colecao = candidato.colecao,
                        raridade = candidato.raridade,
                        imagemUrl = candidato.imagemUrl,
                    ),
                )
            }
            resultado.onFailure { erro ->
                if (erro is kotlinx.coroutines.CancellationException) throw erro
                _eventos.emit("Não foi possível confirmar: ${erro.message ?: "erro desconhecido"}")
                return@launch
            }
            _uiState.update { it.copy(confirmados = it.confirmados + 1) }
            avancar(item.id)
        }
    }

    fun rejeitarTodosEEditarManual() {
        val item = itemAtual() ?: return
        viewModelScope.launch {
            updateInventoryItemUseCase.execute(item.copy(reviewStatus = ReviewStatus.NEEDS_REVIEW))
            _uiState.update { it.copy(pulados = it.pulados + 1) }
            _eventos.emit("Rejeitado. Edite manualmente no detalhe da carta.")
            avancar(item.id)
        }
    }

    fun pular() {
        val item = itemAtual() ?: return
        _uiState.update { it.copy(pulados = it.pulados + 1) }
        avancar(item.id)
    }

    private fun itemAtual(): ScannedCardItem? = pendentes.firstOrNull { it.id == itemAtualId }

    private fun avancar(processadoId: String) {
        itensProcessados += processadoId
        pendentes = pendentes.filterNot { it.id == processadoId }
        itemAtualId = pendentes.firstOrNull()?.id
        carregarItemAtual()
    }

    private fun carregarItemAtual() {
        val item = itemAtual()
        if (item == null) {
            _uiState.update {
                it.copy(itemAtual = null, candidatos = emptyList(), finalizado = true, total = totalSessao)
            }
            return
        }

        viewModelScope.launch {
            val candidatos = listReviewCandidatesUseCase.execute(item.id).map {
                CandidatoRapidoUi(
                    tcgdexId = it.tcgdexId,
                    nome = it.nome,
                    numeroColecao = it.numero.orEmpty(),
                    colecao = it.colecao,
                    raridade = it.raridade,
                    imagemUrl = it.imagemUrl,
                )
            }
            // Ignora resultado atrasado se o usuário já avançou para outro item.
            if (itemAtualId != item.id) return@launch

            _uiState.update {
                it.copy(
                    itemAtual = item.toListItem(),
                    candidatos = candidatos,
                    indiceAtual = itensProcessados.size,
                    finalizado = false,
                    total = totalSessao,
                )
            }
        }
    }
}

private fun ScannedCardItem.toListItem(): InventoryCardListItem {
    val indicador = when {
        confidenceScore >= 85 -> IndicadorConfianca.ALTA
        confidenceScore >= 60 -> IndicadorConfianca.REVISAR
        else -> IndicadorConfianca.BAIXA
    }
    val numeroColecao = listOfNotNull(cardNumber, expansion).joinToString(" • ")
    return InventoryCardListItem(
        id = id,
        batchId = batchId,
        imagemUri = localPhotoUri ?: tcgdexImageUrl,
        nome = name,
        numeroColecao = numeroColecao,
        quantidade = stock,
        confianca = confidenceScore,
        indicador = indicador,
        reviewStatus = reviewStatus,
    )
}

internal const val MENSAGEM_EXCLUIDA = "Carta excluída"
internal const val MENSAGEM_MESCLADA = "SKU já existia no lote: a quantidade foi somada ao item existente"

/** Aceita "12,50", "12.50" e "1.234,56". Retorna null se não for um número. */
internal fun parsePreco(texto: String): Double? {
    val limpo = texto.trim().replace("R$", "").trim()
    if (limpo.isBlank()) return null
    val normalizado = if (limpo.contains(',') && limpo.contains('.')) {
        limpo.replace(".", "").replace(',', '.')
    } else {
        limpo.replace(',', '.')
    }
    return normalizado.toDoubleOrNull()?.takeIf { it >= 0 }
}
