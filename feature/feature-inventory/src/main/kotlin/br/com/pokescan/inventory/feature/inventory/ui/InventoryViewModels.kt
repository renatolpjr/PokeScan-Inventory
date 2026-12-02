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
            val quantidade = _uiState.value.quantidade.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val preco = _uiState.value.preco.replace(',', '.').toDoubleOrNull()

            val atualizado = original.copy(
                name = _uiState.value.nome,
                expansion = _uiState.value.colecao.ifBlank { null },
                cardNumber = _uiState.value.numero.ifBlank { null },
                rarity = _uiState.value.raridade.ifBlank { null },
                language = _uiState.value.idioma,
                condition = runCatching { Condition.valueOf(_uiState.value.condicao) }.getOrDefault(Condition.NM),
                stock = quantidade,
                sku = _uiState.value.sku,
                price = preco,
            )
            updateInventoryItemUseCase.execute(atualizado)
            itemOriginal = atualizado
            _uiState.update { it.copy(podeSalvar = false) }
            _eventos.emit("Alterações salvas com sucesso")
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
            _eventos.emit("Carta excluída")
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

    private var pendentes: List<ScannedCardItem> = emptyList()
    private val itensProcessados = mutableSetOf<String>()
    private var totalSessao: Int = 0

    init {
        viewModelScope.launch {
            observePendingReviewItemsUseCase.execute().collect { items ->
                val pendentesFiltrados = items.filterNot { itensProcessados.contains(it.id) }
                pendentes = pendentesFiltrados
                if (totalSessao == 0) {
                    totalSessao = items.size
                } else {
                    totalSessao = maxOf(totalSessao, itensProcessados.size + pendentesFiltrados.size)
                }

                val idx = _uiState.value.indiceAtual.coerceAtMost((pendentesFiltrados.size - 1).coerceAtLeast(0))
                _uiState.update {
                    it.copy(
                        carregando = false,
                        indiceAtual = idx,
                        total = totalSessao,
                        finalizado = pendentesFiltrados.isEmpty(),
                    )
                }
                carregarItemAtual()
            }
        }
    }

    fun confirmarCandidato(candidato: CandidatoRapidoUi) {
        val item = pendentes.getOrNull(_uiState.value.indiceAtual) ?: return
        viewModelScope.launch {
            confirmItemWithCandidateUseCase.execute(
                item = item,
                candidate = ReviewCandidateOption(
                    tcgdexId = candidato.tcgdexId,
                    nome = candidato.nome,
                    numero = candidato.numeroColecao.ifBlank { null },
                    colecao = null,
                    raridade = candidato.raridade,
                    imagemUrl = candidato.imagemUrl,
                ),
            )
            itensProcessados += item.id
            _uiState.update { it.copy(confirmados = it.confirmados + 1) }
            avancar()
        }
    }

    fun rejeitarTodosEEditarManual() {
        val item = pendentes.getOrNull(_uiState.value.indiceAtual) ?: return
        viewModelScope.launch {
            updateInventoryItemUseCase.execute(item.copy(reviewStatus = ReviewStatus.NEEDS_REVIEW))
            itensProcessados += item.id
            _uiState.update { it.copy(pulados = it.pulados + 1) }
            _eventos.emit("Rejeitado. Edite manualmente no detalhe da carta.")
            avancar()
        }
    }

    fun pular() {
        val item = pendentes.getOrNull(_uiState.value.indiceAtual)
        if (item != null) {
            itensProcessados += item.id
        }
        _uiState.update { it.copy(pulados = it.pulados + 1) }
        avancar()
    }

    private fun avancar() {
        val proximo = _uiState.value.indiceAtual + 1
        if (proximo >= pendentes.size) {
            _uiState.update { it.copy(finalizado = true, itemAtual = null, candidatos = emptyList()) }
        } else {
            _uiState.update { it.copy(indiceAtual = proximo) }
            carregarItemAtual()
        }
    }

    private fun carregarItemAtual() {
        val item = pendentes.getOrNull(_uiState.value.indiceAtual)
        if (item == null) {
            _uiState.update { it.copy(itemAtual = null, candidatos = emptyList(), finalizado = true) }
            return
        }

        viewModelScope.launch {
            val candidatos = listReviewCandidatesUseCase.execute(item.id).map {
                CandidatoRapidoUi(
                    tcgdexId = it.tcgdexId,
                    nome = it.nome,
                    numeroColecao = it.numero.orEmpty(),
                    raridade = it.raridade,
                    imagemUrl = it.imagemUrl,
                )
            }

            _uiState.update {
                it.copy(
                    itemAtual = item.toListItem(),
                    candidatos = candidatos,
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
