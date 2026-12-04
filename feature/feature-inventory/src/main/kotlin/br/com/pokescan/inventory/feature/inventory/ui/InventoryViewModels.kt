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
import br.com.pokescan.inventory.domain.inventory.GetCardIdentityUseCase
import br.com.pokescan.inventory.domain.inventory.GetInventoryItemByIdUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryBulkActionsUseCase
import br.com.pokescan.inventory.domain.inventory.ListReviewCandidatesUseCase
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryBatchesUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ObservePendingReviewItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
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
    private val bulkActions: InventoryBulkActionsUseCase,
) : ViewModel() {

    private val filtros = MutableStateFlow(InventoryFilters())
    private val selecao = MutableStateFlow(SelectionState())
    private val processando = MutableStateFlow(false)

    private val _eventos = MutableSharedFlow<String>()
    val eventos = _eventos.asSharedFlow()

    val uiState: StateFlow<InventoryUiState> = combine(
        observeInventoryBatchesUseCase.execute(),
        observeInventoryItemsUseCase.execute(),
        filtros,
        selecao,
        processando,
    ) { batches, items, filters, selection, busy ->
        val view = buildInventoryView(items, batches.associate { it.id to it.name }, filters)
        InventoryUiState(
            carregando = false,
            secoes = view.sections,
            totalCartas = items.sumOf { it.stock },
            totalPendentesRevisao = items.count {
                it.reviewStatus == ReviewStatus.NEEDS_REVIEW || it.reviewStatus == ReviewStatus.UNIDENTIFIED
            },
            contagemPorAba = view.countsByTab,
            filtros = filters,
            idiomasDisponiveis = view.languages,
            colecoesDisponiveis = view.collections,
            selecionando = selection.active,
            // Seleção só do que ainda existe (itens excluídos/mesclados saem sozinhos).
            selecionados = selection.ids.intersect(items.map { it.id }.toSet()),
            idsVisiveis = view.sections.flatMap { section -> section.itens.map { it.id } },
            processando = busy,
            resumoMotivos = if (filters.tab == InventoryTab.NAO_IDENTIFICADAS) {
                resumirMotivos(view.sections.flatMap { it.itens })
            } else {
                emptyList()
            },
            mensagemVazia = if (items.isEmpty()) {
                "Nenhuma carta registrada ainda. Capture ou importe imagens para começar."
            } else {
                "Nenhuma carta nesta aba com os filtros atuais."
            },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = InventoryUiState(),
    )

    fun selecionarAba(tab: InventoryTab) = filtros.update { it.copy(tab = tab) }.also { limparSelecao() }
    fun buscar(texto: String) = filtros.update { it.copy(busca = texto) }
    fun filtrarIdioma(idioma: String?) = filtros.update { it.copy(idioma = idioma) }
    fun filtrarColecao(colecao: String?) = filtros.update { it.copy(colecao = colecao) }
    fun agrupar(agrupamento: InventoryGrouping) = filtros.update { it.copy(agrupamento = agrupamento) }
    fun limparFiltros() = filtros.update { InventoryFilters(tab = it.tab, agrupamento = it.agrupamento) }

    fun alternarModoSelecao() = selecao.update { if (it.active) SelectionState() else it.copy(active = true) }
    fun limparSelecao() = selecao.update { SelectionState() }

    fun alternarItem(itemId: String) = selecao.update { state ->
        val ids = if (itemId in state.ids) state.ids - itemId else state.ids + itemId
        SelectionState(active = true, ids = ids)
    }

    fun selecionarTodosVisiveis() = selecao.update {
        val visible = uiState.value.idsVisiveis.toSet()
        SelectionState(active = true, ids = if (it.ids.containsAll(visible)) emptySet() else visible)
    }

    fun marcarSelecionadosRevisados() = executar("revisadas") { bulkActions.markReviewed(it) }
    fun excluirSelecionados() = executar("excluídas") { bulkActions.delete(it) }
    fun reprocessarSelecionados() = executar("enviadas para reprocessar") { bulkActions.reprocess(it) }
    fun alterarCondicaoSelecionados(condicao: Condition) =
        executar("com condição ${condicao.name}") { bulkActions.changeCondition(it, condicao) }

    /** Atalhos da aba "Não identificadas": agem em todas, sem precisar selecionar. */
    fun reprocessarTodasNaoIdentificadas() = executarEm(idsDaAba(InventoryTab.NAO_IDENTIFICADAS), "enviadas para reprocessar") {
        bulkActions.reprocess(it)
    }

    fun excluirTodasNaoIdentificadas() = executarEm(idsDaAba(InventoryTab.NAO_IDENTIFICADAS), "excluídas") {
        bulkActions.delete(it)
    }

    private fun idsDaAba(tab: InventoryTab): List<String> =
        if (uiState.value.filtros.tab == tab) uiState.value.idsVisiveis else emptyList()

    private fun executar(acao: String, block: suspend (Collection<String>) -> Int) =
        executarEm(uiState.value.selecionados.toList(), acao, block)

    private fun executarEm(ids: List<String>, acao: String, block: suspend (Collection<String>) -> Int) {
        if (ids.isEmpty() || processando.value) return
        viewModelScope.launch {
            processando.value = true
            val resultado = runCatching { block(ids) }
            processando.value = false
            resultado.onSuccess { count ->
                limparSelecao()
                _eventos.emit("$count carta(s) $acao")
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                _eventos.emit("Falha: ${error.message ?: "erro desconhecido"}")
            }
        }
    }

    private data class SelectionState(val active: Boolean = false, val ids: Set<String> = emptySet())
}

internal data class InventoryView(
    val sections: List<InventoryBatchSection>,
    val countsByTab: Map<InventoryTab, Int>,
    val languages: List<String>,
    val collections: List<String>,
)

internal fun InventoryTab.accepts(status: ReviewStatus): Boolean = when (this) {
    InventoryTab.PRONTAS -> status == ReviewStatus.AUTO_APPROVED || status == ReviewStatus.CONFIRMED
    InventoryTab.REVISAR -> status == ReviewStatus.NEEDS_REVIEW
    InventoryTab.NAO_IDENTIFICADAS -> status == ReviewStatus.UNIDENTIFIED
    InventoryTab.TODAS -> true
}

/** Filtra, agrupa e conta os itens do inventário (função pura, testada à parte). */
internal fun buildInventoryView(
    items: List<ScannedCardItem>,
    batchNames: Map<String, String>,
    filters: InventoryFilters,
): InventoryView {
    val needle = normalizeForSearch(filters.busca)
    val byFilters = items.filter { item ->
        (filters.idioma == null || item.language == filters.idioma) &&
            (filters.colecao == null || item.expansion == filters.colecao) &&
            (needle.isEmpty() || listOfNotNull(item.name, item.cardNumber, item.expansion, item.sku, item.tcgdexId)
                .any { normalizeForSearch(it).contains(needle) })
    }
    val counts = InventoryTab.entries.associateWith { tab -> byFilters.count { tab.accepts(it.reviewStatus) } }
    val visible = byFilters.filter { filters.tab.accepts(it.reviewStatus) }.sortedByDescending { it.createdAt }

    val groups: Map<String, List<ScannedCardItem>> = when (filters.agrupamento) {
        InventoryGrouping.LOTE -> visible.groupBy { batchNames[it.batchId] ?: "Lote ${it.batchId.take(8)}" }
        InventoryGrouping.COLECAO -> visible.groupBy { it.expansion ?: "Sem coleção" }
        InventoryGrouping.IDIOMA -> visible.groupBy { it.language }
        InventoryGrouping.NENHUM -> if (visible.isEmpty()) emptyMap() else mapOf("" to visible)
    }
    val sections = groups.map { (title, grouped) ->
        InventoryBatchSection(
            batchId = title,
            nomeLote = title,
            itens = grouped.map { it.toListItem() },
        )
    }
    return InventoryView(
        sections = sections,
        countsByTab = counts,
        languages = items.map { it.language }.distinct().sorted(),
        collections = items.mapNotNull { it.expansion }.distinct().sorted(),
    )
}

private fun normalizeForSearch(value: String): String =
    java.text.Normalizer.normalize(value.trim().lowercase(), java.text.Normalizer.Form.NFD)
        .replace("\\p{Mn}+".toRegex(), "")

@HiltViewModel
class CardDetailViewModel @Inject constructor(
    private val getInventoryItemByIdUseCase: GetInventoryItemByIdUseCase,
    private val updateInventoryItemUseCase: UpdateInventoryItemUseCase,
    private val markItemReviewedUseCase: MarkItemReviewedUseCase,
    private val deleteInventoryItemUseCase: DeleteInventoryItemUseCase,
    private val getCardIdentityUseCase: GetCardIdentityUseCase,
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
    fun atualizarPreco(valor: String) = _uiState.update { it.copy(preco = valor, precoDoMercado = false, podeSalvar = true) }

    /**
     * O botão "Atualizar preço" já gravou o preço de mercado no item: relê o item e mostra o novo
     * preço (e a raridade, se veio junto) sem descartar outras edições ainda não salvas.
     */
    fun aplicarPrecoDeMercado() {
        viewModelScope.launch {
            val salvo = getInventoryItemByIdUseCase.execute(itemId) ?: return@launch
            val original = itemOriginal ?: return@launch
            itemOriginal = original.copy(
                price = salvo.price,
                priceFromMarket = salvo.priceFromMarket,
                rarity = original.rarity ?: salvo.rarity,
            )
            _uiState.update {
                it.copy(
                    preco = salvo.price?.let(::formatarPrecoCampo).orEmpty(),
                    precoDoMercado = salvo.priceFromMarket,
                    raridade = it.raridade.ifBlank { salvo.rarity.orEmpty() },
                )
            }
            salvo.price?.let { _eventos.emit("Preço de venda atualizado: ${formatarReais(it)}") }
        }
    }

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
                // Preço digitado à mão deixa de acompanhar o MYP Cards.
                priceFromMarket = original.priceFromMarket && preco == original.price,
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
            _uiState.update { it.copy(reviewStatus = ReviewStatus.CONFIRMED, sugestao = null) }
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
                    preco = item.price?.let(::formatarPrecoCampo).orEmpty(),
                    precoDoMercado = item.priceFromMarket,
                    confianca = item.confidenceScore,
                    reviewStatus = item.reviewStatus,
                    sugestao = item.recognitionIssue
                        ?.takeIf { item.reviewStatus != ReviewStatus.CONFIRMED }
                        ?.let(RecognitionAdvice::para),
                    podeExcluir = true,
                )
            }
            val identidade = runCatching { getCardIdentityUseCase.execute(item) }.getOrNull()
            _uiState.update { it.copy(identidade = identidade) }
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
    private val deleteInventoryItemUseCase: DeleteInventoryItemUseCase,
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

    /** Lixeira da revisão rápida: apaga a carta atual do inventário e segue para a próxima. */
    fun excluirAtual() {
        val item = itemAtual() ?: return
        viewModelScope.launch {
            val resultado = runCatching { deleteInventoryItemUseCase.execute(item.id) }
            resultado.onFailure { erro ->
                if (erro is kotlinx.coroutines.CancellationException) throw erro
                _eventos.emit("Não foi possível excluir: ${erro.message ?: "erro desconhecido"}")
                return@launch
            }
            _uiState.update { it.copy(excluidos = it.excluidos + 1) }
            _eventos.emit(MENSAGEM_EXCLUIDA)
            avancar(item.id)
        }
    }

    /** Carrossel: vai para o próximo item sem resolver o atual (ele continua na fila). */
    fun pular() {
        val pos = pendentes.indexOfFirst { it.id == itemAtualId }
        if (pos >= 0 && pos + 1 < pendentes.size) irPara(pos + 1)
    }

    /** Carrossel: o usuário deslizou para outra carta. */
    fun irPara(posicao: Int) {
        val item = pendentes.getOrNull(posicao) ?: return
        if (item.id == itemAtualId) return
        itemAtualId = item.id
        carregarItemAtual()
    }

    private fun itemAtual(): ScannedCardItem? = pendentes.firstOrNull { it.id == itemAtualId }

    private fun avancar(processadoId: String) {
        val posicao = pendentes.indexOfFirst { it.id == processadoId }.coerceAtLeast(0)
        itensProcessados += processadoId
        pendentes = pendentes.filterNot { it.id == processadoId }
        // Fica na mesma posição: o próximo item "desliza" para o lugar do resolvido.
        itemAtualId = pendentes.getOrNull(posicao.coerceAtMost(pendentes.size - 1))?.id
        carregarItemAtual()
    }

    private fun carregarItemAtual() {
        val item = itemAtual()
        if (item == null) {
            _uiState.update {
                it.copy(itemAtual = null, candidatos = emptyList(), finalizado = true, total = totalSessao, fila = emptyList())
            }
            return
        }
        // Atualiza o carrossel na hora (as candidatas chegam logo depois).
        _uiState.update {
            it.copy(
                fila = pendentes.map { p -> p.toListItem() },
                posicaoFila = pendentes.indexOfFirst { p -> p.id == item.id }.coerceAtLeast(0),
                itemAtual = item.toListItem(),
                candidatos = if (it.itemAtual?.id == item.id) it.candidatos else emptyList(),
            )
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
        idioma = language,
        sku = sku,
        sugestao = recognitionIssue
            ?.takeIf { reviewStatus == ReviewStatus.UNIDENTIFIED || reviewStatus == ReviewStatus.NEEDS_REVIEW }
            ?.let(RecognitionAdvice::para),
    )
}

/** Sugestões distintas dos itens (na ordem de quantidade), para o resumo da aba "Não identificadas". */
internal fun resumirMotivos(itens: List<InventoryCardListItem>): List<Pair<SugestaoReconhecimento, Int>> =
    itens.mapNotNull { it.sugestao }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .map { it.key to it.value }

internal const val MENSAGEM_EXCLUIDA = "Carta excluída"
internal const val MENSAGEM_MESCLADA = "SKU já existia no lote: a quantidade foi somada ao item existente"

/** Aceita "12,50", "12.50" e "1.234,56". Retorna null se não for um número. */
/** "0,06" / "1234,50": formato que o campo de preço mostra e que [parsePreco] lê de volta. */
internal fun formatarPrecoCampo(valor: Double): String = String.format(Locale("pt", "BR"), "%.2f", valor)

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
