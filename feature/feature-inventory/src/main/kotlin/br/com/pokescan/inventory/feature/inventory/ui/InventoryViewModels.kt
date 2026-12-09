package br.com.pokescan.inventory.feature.inventory.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.ManualCardLookup
import br.com.pokescan.inventory.domain.inventory.ReviewRules
import br.com.pokescan.inventory.domain.inventory.ConfirmItemWithCandidateUseCase
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryBulkActionsUseCase
import br.com.pokescan.inventory.domain.inventory.ListReviewCandidatesUseCase
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryBatchesUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ObservePendingReviewItemsUseCase
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import br.com.pokescan.inventory.domain.inventory.photo.RotateItemPhotoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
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

    private val _eventos = eventChannel<InventoryEvent>()
    val eventos = _eventos.receiveAsFlow()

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
            totalPendentesRevisao = items.count { ReviewRules.pendente(it.reviewStatus) },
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
        // Eagerly (e não WhileSubscribed): as ações em lote leem uiState.value (ids visíveis e
        // selecionados), que precisa estar atualizado mesmo entre recomposições.
        started = SharingStarted.Eagerly,
        initialValue = InventoryUiState(),
    )

    fun onAction(action: InventoryAction) {
        when (action) {
            is InventoryAction.SelecionarAba -> selecionarAba(action.tab)
            is InventoryAction.Buscar -> buscar(action.texto)
            is InventoryAction.FiltrarIdioma -> filtrarIdioma(action.idioma)
            is InventoryAction.FiltrarColecao -> filtrarColecao(action.colecao)
            is InventoryAction.Agrupar -> agrupar(action.agrupamento)
            InventoryAction.LimparFiltros -> limparFiltros()
            InventoryAction.AlternarModoSelecao -> alternarModoSelecao()
            InventoryAction.LimparSelecao -> limparSelecao()
            is InventoryAction.AlternarItem -> alternarItem(action.itemId)
            InventoryAction.SelecionarTodosVisiveis -> selecionarTodosVisiveis()
            InventoryAction.MarcarSelecionadosRevisados -> marcarSelecionadosRevisados()
            InventoryAction.ExcluirSelecionados -> excluirSelecionados()
            InventoryAction.ReprocessarSelecionados -> reprocessarSelecionados()
            is InventoryAction.AlterarCondicaoSelecionados -> alterarCondicaoSelecionados(action.condicao)
            InventoryAction.ReprocessarTodasNaoIdentificadas -> reprocessarTodasNaoIdentificadas()
            InventoryAction.ExcluirTodasNaoIdentificadas -> excluirTodasNaoIdentificadas()
        }
    }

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
                _eventos.send(InventoryEvent.Mensagem("$count carta(s) $acao"))
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                _eventos.send(InventoryEvent.Mensagem("Falha: ${error.message ?: "erro desconhecido"}"))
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

/**
 * Selo da carta. Segue a situação, como as abas ([ReviewRules]): antes ele vinha só da confiança, e
 * carta aprovada automaticamente com 60–84% (o limite padrão é 60%) mostrava "Revisar" estando em
 * Prontas, com a aba Revisar vazia.
 */
internal fun indicadorDe(status: ReviewStatus, confianca: Int): IndicadorConfianca = when {
    // Revisada à mão: o selo mostra isso, não a confiança da leitura.
    status == ReviewStatus.CONFIRMED -> IndicadorConfianca.REVISADA
    ReviewRules.precisaRevisar(status) -> IndicadorConfianca.REVISAR
    status == ReviewStatus.UNIDENTIFIED -> IndicadorConfianca.BAIXA
    confianca >= 85 -> IndicadorConfianca.ALTA
    else -> IndicadorConfianca.MEDIA
}

internal fun InventoryTab.accepts(status: ReviewStatus): Boolean = when (this) {
    InventoryTab.PRONTAS -> ReviewRules.pronta(status)
    InventoryTab.REVISAR -> ReviewRules.precisaRevisar(status)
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
            (needle.isEmpty() || listOfNotNull(item.name, item.originalName, item.cardNumber, item.expansion, item.sku, item.tcgdexId)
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
class QuickReviewViewModel @Inject constructor(
    private val observePendingReviewItemsUseCase: ObservePendingReviewItemsUseCase,
    private val listReviewCandidatesUseCase: ListReviewCandidatesUseCase,
    private val confirmItemWithCandidateUseCase: ConfirmItemWithCandidateUseCase,
    private val markItemReviewedUseCase: MarkItemReviewedUseCase,
    private val updateInventoryItemUseCase: UpdateInventoryItemUseCase,
    private val deleteInventoryItemUseCase: DeleteInventoryItemUseCase,
    private val bulkActions: InventoryBulkActionsUseCase? = null,
    private val observeInventoryItemsUseCase: ObserveInventoryItemsUseCase? = null,
    private val rotateItemPhotoUseCase: RotateItemPhotoUseCase? = null,
    private val manualCardLookup: ManualCardLookup? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickReviewUiState())
    val uiState = _uiState.asStateFlow()

    private val _eventos = eventChannel<InventoryEvent>()
    val eventos = _eventos.receiveAsFlow()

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

    fun onAction(action: QuickReviewAction) {
        when (action) {
            is QuickReviewAction.IrPara -> irPara(action.posicao)
            is QuickReviewAction.Confirmar -> confirmarCandidato(action.candidato)
            QuickReviewAction.RejeitarEEditar -> rejeitarTodosEEditarManual()
            QuickReviewAction.Pular -> pular()
            QuickReviewAction.ExcluirAtual -> excluirAtual()
            QuickReviewAction.ReprocessarAtual -> reprocessarAtual()
            is QuickReviewAction.GirarFoto -> girarFoto(action.itemId, action.graus)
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
                _eventos.send(InventoryEvent.Mensagem("Não foi possível confirmar: ${erro.message ?: "erro desconhecido"}"))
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
            _eventos.send(InventoryEvent.Mensagem("Rejeitado. Edite manualmente no detalhe da carta."))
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
                _eventos.send(InventoryEvent.Mensagem("Não foi possível excluir: ${erro.message ?: "erro desconhecido"}"))
                return@launch
            }
            _uiState.update { it.copy(excluidos = it.excluidos + 1) }
            _eventos.send(InventoryEvent.CartaRemovida(MENSAGEM_EXCLUIDA))
            avancar(item.id)
        }
    }

    /**
     * Reprocessa a foto da carta atual (mesmo fluxo do Inventário): sai da fila desta revisão e,
     * quando o reconhecimento termina, o resultado aparece num snackbar. Se voltar para revisão,
     * entra de novo na fila.
     */
    /**
     * Grava o giro no arquivo da foto da carta [itemId] (ou numa cópia, sem permissão de escrita).
     * A miniatura recarrega pela nova revisão da foto; o snackbar oferece reprocessar.
     */
    fun girarFoto(itemId: String, graus: Int) {
        val girar = rotateItemPhotoUseCase ?: return
        viewModelScope.launch {
            val resultado = runCatching { girar.execute(itemId, graus) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrElse { PhotoRotationResult.Failed(it.message ?: "erro desconhecido") }
            when (resultado) {
                is PhotoRotationResult.Saved -> {
                    FotoRevisoes.marcarAlterada(resultado.uri)
                    _eventos.send(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA))
                }
                is PhotoRotationResult.SavedCopy -> {
                    // O item passou a apontar para a cópia: a fila (Flow do repositório) já traz a URI nova.
                    FotoRevisoes.marcarAlterada(resultado.uri)
                    _eventos.send(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA_COPIA))
                }
                is PhotoRotationResult.Failed ->
                    _eventos.send(InventoryEvent.Mensagem("Não foi possível girar a foto: ${resultado.reason}"))
            }
        }
    }

    fun reprocessarAtual() {
        val item = itemAtual() ?: return
        val acoes = bulkActions ?: return
        val foto = item.localPhotoUri
        viewModelScope.launch {
            if (foto.isNullOrBlank()) {
                _eventos.send(InventoryEvent.Mensagem("Esta carta não tem foto para reprocessar."))
                return@launch
            }
            val desde = System.currentTimeMillis() - 2_000L
            val enviados = runCatching { acoes.reprocess(listOf(item.id)) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrDefault(0)
            if (enviados == 0) {
                _eventos.send(InventoryEvent.Mensagem("Não foi possível reprocessar esta carta."))
                return@launch
            }
            _uiState.update { it.copy(reprocessados = it.reprocessados + 1) }
            _eventos.send(InventoryEvent.Mensagem("Reprocessando a foto…"))
            avancar(item.id)
            val observar = observeInventoryItemsUseCase ?: return@launch
            val novo = aguardarReprocessamento(observar, foto, desde, item.batchId)
            _eventos.send(InventoryEvent.Mensagem(MENSAGEM_REPROCESSADA + descreverReprocessamento(novo)))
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

    /**
     * Cartas do catálogo com a mesma numeração completa do item ("079/071") que o reconhecimento
     * não guardou: itens de lotes antigos só têm 3 candidatas gravadas (Rabsca SV2P × Excadrill SV5M).
     */
    private suspend fun mesmoNumeroNoCatalogo(item: ScannedCardItem, salvas: List<CandidatoRapidoUi>): List<CandidatoRapidoUi> {
        val lookup = manualCardLookup ?: return emptyList()
        val numero = item.cardNumber?.trim().orEmpty()
        if (numeroDigitado(numero) != NumeroDigitado.COMPLETO) return emptyList()
        val ids = salvas.map { it.tcgdexId }.toSet()
        return runCatching {
            lookup.findCards(language = CatalogLanguages.catalogCode(item.languageCode), number = numero, setId = null, setText = null)
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrDefault(emptyList())
            .filterNot { it.tcgdexId in ids }
            .map { carta ->
                CandidatoRapidoUi(
                    tcgdexId = carta.tcgdexId,
                    nome = carta.name,
                    numeroColecao = carta.fullNumber,
                    colecao = carta.setName,
                    raridade = carta.rarity,
                    imagemUrl = carta.imageUrl,
                )
            }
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
            val candidatos = listReviewCandidatesUseCase.execute(item.id, CatalogLanguages.catalogCode(item.languageCode)).map {
                CandidatoRapidoUi(
                    tcgdexId = it.tcgdexId,
                    nome = it.nome,
                    numeroColecao = it.numero.orEmpty(),
                    colecao = it.colecao,
                    raridade = it.raridade,
                    imagemUrl = it.imagemUrl,
                )
            }.let { salvas -> salvas + mesmoNumeroNoCatalogo(item, salvas) }.take(MAX_CANDIDATAS)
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

internal fun ScannedCardItem.toListItem(): InventoryCardListItem {
    val indicador = indicadorDe(reviewStatus, confidenceScore)
    val numeroColecao = listOfNotNull(cardNumber, expansion).joinToString(" • ")
    return InventoryCardListItem(
        id = id,
        batchId = batchId,
        imagemUri = localPhotoUri ?: tcgdexImageUrl,
        // "Excadrill (079/071)": nome + numeração na lista e na revisão rápida (o banco guarda só o nome).
        nome = ItemNames.displayName(name, cardNumber),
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
        .groupingBy { it.copy(lido = null) }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .map { it.key to it.value }

internal const val MENSAGEM_EXCLUIDA = "Carta excluída"
internal const val MENSAGEM_REVISADA = "Carta marcada como revisada"
internal const val MENSAGEM_REVISADA_SOMADA = "Carta revisada e somada a outra carta igual do lote"

/** Candidatas mostradas na revisão rápida (gravadas pelo reconhecimento + mesma numeração no catálogo). */
internal const val MAX_CANDIDATAS = 12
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
