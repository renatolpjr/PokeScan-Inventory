package br.com.pokescan.inventory.feature.inventory.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.CardNumberInput
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.DeleteInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.GetCardIdentityUseCase
import br.com.pokescan.inventory.domain.inventory.GetInventoryItemByIdUseCase
import br.com.pokescan.inventory.domain.inventory.InventoryBulkActionsUseCase
import br.com.pokescan.inventory.domain.inventory.ManualCardLookup
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import br.com.pokescan.inventory.domain.inventory.SetSuggestion
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.UpdateInventoryItemUseCase
import br.com.pokescan.inventory.domain.inventory.UpsertScannedCardUseCase
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRequest
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CardDetailViewModel @Inject constructor(
    private val getInventoryItemByIdUseCase: GetInventoryItemByIdUseCase,
    private val updateInventoryItemUseCase: UpdateInventoryItemUseCase,
    private val markItemReviewedUseCase: MarkItemReviewedUseCase,
    private val deleteInventoryItemUseCase: DeleteInventoryItemUseCase,
    private val getCardIdentityUseCase: GetCardIdentityUseCase,
    private val cardDataRepository: CardDataRepository,
    private val manualCardLookup: ManualCardLookup,
    private val bulkActions: InventoryBulkActionsUseCase,
    private val observeInventoryItemsUseCase: ObserveInventoryItemsUseCase,
    private val upsertScannedCardUseCase: UpsertScannedCardUseCase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val itemId: String = checkNotNull(savedStateHandle["itemId"])
    private var itemOriginal: ScannedCardItem? = null

    /** Idioma do catálogo da carta ("zh" do item → "zh-tw"). */
    private var idiomaCatalogo: String = "pt"

    /** Campos que o usuário digitou nesta edição: não são trocados pelo catálogo sem confirmação. */
    private val digitadosAMao = mutableSetOf<CampoDigitado>()

    /** Carta do catálogo aplicada pelo número/coleção (gravada em "Salvar"). */
    private var cartaEscolhida: CardMatch? = null

    private var buscaColecao: Job? = null
    private var buscaCarta: Job? = null

    private val _uiState = MutableStateFlow(CardDetailUiState())
    val uiState = _uiState.asStateFlow()

    private val _eventos = eventChannel<InventoryEvent>()
    val eventos = _eventos.receiveAsFlow()

    init {
        carregar()
    }

    fun onAction(action: CardDetailAction) {
        when (action) {
            is CardDetailAction.AtualizarNome -> atualizarNome(action.valor)
            is CardDetailAction.AtualizarColecao -> atualizarColecao(action.valor)
            is CardDetailAction.EscolherColecao -> escolherColecao(action.colecao)
            CardDetailAction.FecharSugestoesColecao -> fecharSugestoesColecao()
            is CardDetailAction.AtualizarNumero -> atualizarNumero(action.valor)
            is CardDetailAction.AtualizarRaridade -> atualizarRaridade(action.valor)
            is CardDetailAction.AtualizarIdioma -> atualizarIdioma(action.valor)
            is CardDetailAction.AtualizarCondicao -> atualizarCondicao(action.valor)
            is CardDetailAction.AtualizarQuantidade -> atualizarQuantidade(action.valor)
            is CardDetailAction.AtualizarSku -> atualizarSku(action.valor)
            is CardDetailAction.AtualizarPreco -> atualizarPreco(action.valor)
            is CardDetailAction.EscolherCarta -> escolherCarta(action.carta)
            CardDetailAction.DescartarOpcoesCarta -> descartarOpcoesCarta()
            is CardDetailAction.ResponderSubstituicao -> responderSubstituicao(action.substituir)
            CardDetailAction.Reprocessar -> reprocessar()
            CardDetailAction.Salvar -> salvarEdicao()
            CardDetailAction.MarcarRevisado -> marcarRevisado()
            CardDetailAction.Excluir -> excluirCarta()
        }
    }

    fun atualizarNome(valor: String) {
        digitadosAMao += CampoDigitado.NOME
        _uiState.update { it.copy(nome = valor, podeSalvar = true) }
    }

    fun atualizarRaridade(valor: String) {
        digitadosAMao += CampoDigitado.RARIDADE
        _uiState.update { it.copy(raridade = valor, podeSalvar = true) }
    }

    fun atualizarIdioma(valor: String) = _uiState.update { it.copy(idioma = valor, podeSalvar = true) }
    fun atualizarCondicao(valor: String) = _uiState.update { it.copy(condicao = valor, podeSalvar = true) }
    fun atualizarQuantidade(valor: String) = _uiState.update { it.copy(quantidade = valor, podeSalvar = true) }
    fun atualizarSku(valor: String) = _uiState.update { it.copy(sku = valor, podeSalvar = true) }
    fun atualizarPreco(valor: String) = _uiState.update { it.copy(preco = valor, precoDoMercado = false, podeSalvar = true) }

    // ------------------------------------------------------------------ coleção (autocompletar)

    /** Texto livre; a partir do 3º caractere pesquisa as coleções do idioma da carta. */
    fun atualizarColecao(valor: String) {
        _uiState.update { it.copy(colecao = valor, colecaoId = null, podeSalvar = true) }
        buscaColecao?.cancel()
        if (valor.trim().length < MIN_CARACTERES_COLECAO) {
            _uiState.update { it.copy(sugestoesColecao = emptyList()) }
            return
        }
        buscaColecao = viewModelScope.launch {
            delay(ESPERA_DIGITACAO_COLECAO_MS)
            val sugestoes = runCatching { manualCardLookup.searchSets(valor, idiomaCatalogo) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(sugestoesColecao = sugestoes) }
        }
    }

    fun escolherColecao(colecao: SetSuggestion) {
        buscaColecao?.cancel()
        _uiState.update {
            it.copy(colecao = colecao.name, colecaoId = colecao.id, sugestoesColecao = emptyList(), podeSalvar = true)
        }
        agendarBuscaCarta(esperaMs = 0)
    }

    fun fecharSugestoesColecao() = _uiState.update { it.copy(sugestoesColecao = emptyList()) }

    // ------------------------------------------------------------------ número → dados da carta

    fun atualizarNumero(valor: String) {
        _uiState.update { it.copy(numero = valor, podeSalvar = true) }
        agendarBuscaCarta()
    }

    fun escolherCarta(carta: CardMatch) {
        _uiState.update { it.copy(opcoesCarta = emptyList()) }
        aplicar(carta)
    }

    fun descartarOpcoesCarta() = _uiState.update { it.copy(opcoesCarta = emptyList()) }

    /** Resposta ao aviso "substituir o que você digitou?". */
    fun responderSubstituicao(substituir: Boolean) {
        val pendente = _uiState.value.substituicao ?: return
        _uiState.update { it.copy(substituicao = null) }
        preencher(pendente.carta, manterDigitados = !substituir)
    }

    private fun agendarBuscaCarta(esperaMs: Long = ESPERA_DIGITACAO_NUMERO_MS) {
        buscaCarta?.cancel()
        if (!CardNumberInput.isSearchable(_uiState.value.numero)) {
            _uiState.update { it.copy(avisoBusca = null, buscandoCarta = false) }
            return
        }
        buscaCarta = viewModelScope.launch {
            delay(esperaMs)
            buscarCarta()
        }
    }

    private suspend fun buscarCarta() {
        val estado = _uiState.value
        _uiState.update { it.copy(buscandoCarta = true, avisoBusca = null) }
        val cartas = runCatching {
            manualCardLookup.findCards(
                language = idiomaCatalogo,
                number = estado.numero,
                setId = estado.colecaoId,
                setText = estado.colecao.takeIf { estado.colecaoId == null },
                name = estado.nome,
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        _uiState.update { it.copy(buscandoCarta = false) }
        when {
            cartas.isEmpty() -> _uiState.update {
                it.copy(avisoBusca = avisoSemCarta(estado.numero, estado.colecao.takeIf { c -> c.isNotBlank() }))
            }
            cartas.size == 1 -> aplicar(cartas.single())
            // Impressões diferentes (normal/holo) ou coleções que o texto não separou.
            else -> _uiState.update { it.copy(opcoesCarta = cartas) }
        }
    }

    private fun aplicar(carta: CardMatch) {
        val estado = _uiState.value
        val conflitos = conflitosComDigitados(estado, carta, digitadosAMao)
        if (conflitos.isNotEmpty()) {
            _uiState.update { it.copy(substituicao = SubstituicaoPendente(carta, conflitos)) }
            return
        }
        preencher(carta, manterDigitados = false)
    }

    private fun preencher(carta: CardMatch, manterDigitados: Boolean) {
        cartaEscolhida = carta
        _uiState.update {
            preencherComCarta(it, carta, if (manterDigitados) digitadosAMao.toSet() else emptySet())
        }
        if (!manterDigitados) digitadosAMao.clear()
        viewModelScope.launch { complementarPelaIntegracao(carta) }
    }

    /**
     * Raridade/imagem que o catálogo local não tem: cache → PokéWallet (chinês) → TCGdex, pelo
     * mesmo fluxo do detalhe. Só completa o que está vazio.
     */
    private suspend fun complementarPelaIntegracao(carta: CardMatch) {
        if (!carta.rarity.isNullOrBlank() && !carta.imageUrl.isNullOrBlank()) return
        val resultado = runCatching {
            cardDataRepository.getCard(
                CardDataRequest(tcgdexId = carta.tcgdexId, languageCode = carta.language, requireRarity = carta.rarity.isNullOrBlank()),
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return
        if (cartaEscolhida?.tcgdexId != carta.tcgdexId) return
        if (carta.imageUrl.isNullOrBlank() && !resultado.data.imageUrl.isNullOrBlank()) {
            cartaEscolhida = carta.copy(imageUrl = resultado.data.imageUrl)
        }
        val raridade = resultado.data.rarity?.takeIf { it.isNotBlank() }
        _uiState.update {
            it.copy(
                fonteDados = descreverFonte(resultado),
                raridade = if (it.raridade.isBlank() && raridade != null) raridade else it.raridade,
            )
        }
    }

    // ------------------------------------------------------------------ reprocessar

    /** Devolve a foto à fila de reconhecimento e mostra o resultado quando ele chegar. */
    fun reprocessar() {
        val item = itemOriginal ?: return
        val foto = item.localPhotoUri
        if (foto.isNullOrBlank()) {
            viewModelScope.launch { _eventos.send(InventoryEvent.Mensagem("Esta carta não tem foto para reprocessar.")) }
            return
        }
        if (_uiState.value.reprocessando) return
        viewModelScope.launch {
            _uiState.update { it.copy(reprocessando = true) }
            val desde = System.currentTimeMillis() - MARGEM_RELOGIO_MS
            val enviados = runCatching { bulkActions.reprocess(listOf(item.id)) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(0)
            if (enviados == 0) {
                _uiState.update { it.copy(reprocessando = false) }
                _eventos.send(InventoryEvent.Mensagem("Não foi possível reprocessar esta carta."))
                return@launch
            }
            val novo = aguardarReprocessamento(observeInventoryItemsUseCase, foto, desde, item.batchId)
            _eventos.send(InventoryEvent.CartaRemovida(MENSAGEM_REPROCESSADA + descreverReprocessamento(novo)))
        }
    }

    // ------------------------------------------------------------------ salvar / revisar / excluir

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
            salvo.price?.let { _eventos.send(InventoryEvent.Mensagem("Preço de venda atualizado: ${formatarReais(it)}")) }
        }
    }

    fun salvarEdicao() {
        val original = itemOriginal ?: return
        viewModelScope.launch {
            val estado = _uiState.value
            val quantidade = estado.quantidade.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val preco = parsePreco(estado.preco)
            if (estado.preco.isNotBlank() && preco == null) {
                _eventos.send(InventoryEvent.Mensagem("Preço inválido: use o formato 12,50 ou 1.234,56"))
                return@launch
            }
            val skuEditado = original.skuManuallyEdited || estado.sku.trim() != original.sku
            val escolhida = cartaEscolhida

            val atualizado = original.copy(
                // Carta escolhida pelo número/coleção: vira a identificação confirmada do item,
                // e o SKU segue a regra de sempre (recalculado se não foi editado à mão).
                tcgdexId = escolhida?.tcgdexId ?: original.tcgdexId,
                tcgdexImageUrl = escolhida?.imageUrl ?: original.tcgdexImageUrl,
                reviewStatus = if (escolhida != null) ReviewStatus.CONFIRMED else original.reviewStatus,
                recognitionIssue = if (escolhida != null) null else original.recognitionIssue,
                name = estado.nome,
                expansion = estado.colecao.ifBlank { null },
                cardNumber = estado.numero.trim().ifBlank { null },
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
                    _eventos.send(InventoryEvent.CartaRemovida(MENSAGEM_MESCLADA))
                    return@launch
                }
                // Total digitado ("036/103") numa coleção sem total no catálogo (PokéWallet):
                // a coleção aprende, para as próximas cartas e para o código do MYP.
                escolhida?.let { carta ->
                    CardNumberInput.parse(estado.numero)?.second?.trimStart('0')?.toIntOrNull()?.let { total ->
                        runCatching { upsertScannedCardUseCase.learnPrintedTotal(carta.tcgdexId, carta.language, total) }
                            .onFailure { if (it is CancellationException) throw it }
                    }
                }
                val salvo = getInventoryItemByIdUseCase.execute(idFinal) ?: atualizado
                itemOriginal = salvo
                cartaEscolhida = null
                digitadosAMao.clear()
                _uiState.update {
                    it.copy(
                        podeSalvar = false,
                        sku = salvo.sku,
                        reviewStatus = salvo.reviewStatus,
                        sugestao = if (salvo.reviewStatus == ReviewStatus.CONFIRMED) null else it.sugestao,
                    )
                }
                _eventos.send(InventoryEvent.Mensagem("Alterações salvas com sucesso"))
            }.onFailure { erro ->
                if (erro is CancellationException) throw erro
                _eventos.send(InventoryEvent.Mensagem("Não foi possível salvar: ${erro.message ?: "erro desconhecido"}"))
            }
        }
    }

    fun marcarRevisado() {
        viewModelScope.launch {
            markItemReviewedUseCase.execute(itemId)
            _uiState.update { it.copy(reviewStatus = ReviewStatus.CONFIRMED, sugestao = null) }
            _eventos.send(InventoryEvent.Mensagem("Carta marcada como revisada"))
        }
    }

    fun excluirCarta() {
        viewModelScope.launch {
            deleteInventoryItemUseCase.execute(itemId)
            _eventos.send(InventoryEvent.CartaRemovida(MENSAGEM_EXCLUIDA))
        }
    }

    private fun carregar() {
        viewModelScope.launch {
            val item = getInventoryItemByIdUseCase.execute(itemId)
            if (item == null) {
                _eventos.send(InventoryEvent.Mensagem("Carta não encontrada"))
                _uiState.update { it.copy(carregando = false) }
                return@launch
            }
            itemOriginal = item
            idiomaCatalogo = CatalogLanguages.catalogCode(item.languageCode)
            val identidade = runCatching { getCardIdentityUseCase.execute(item) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            _uiState.update {
                it.copy(
                    carregando = false,
                    itemId = item.id,
                    imagemUri = item.localPhotoUri ?: item.tcgdexImageUrl,
                    temFoto = !item.localPhotoUri.isNullOrBlank(),
                    nome = item.name,
                    nomeOriginal = item.originalName,
                    colecao = item.expansion ?: identidade?.setName.orEmpty(),
                    numero = numeroCompleto(item.cardNumber, identidade?.fullNumber),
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
                    identidade = identidade,
                )
            }
            carregarDadosDaCarta(item)
        }
    }

    /**
     * Dados da carta pelo fluxo resiliente (cache → TCGdex → PokéWallet; chinês: PokéWallet antes).
     * Mostra a fonte e, se o item ainda não tem raridade, sugere a encontrada (o usuário confirma
     * em "Salvar").
     */
    private suspend fun carregarDadosDaCarta(item: ScannedCardItem) {
        if (item.tcgdexId.isBlank() || item.tcgdexId.startsWith(UNIDENTIFIED_ID)) return
        val resultado = runCatching {
            cardDataRepository.getCard(
                CardDataRequest(tcgdexId = item.tcgdexId, languageCode = idiomaCatalogo, requireRarity = item.rarity.isNullOrBlank()),
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return
        val raridadeEncontrada = resultado.data.rarity?.takeIf { it.isNotBlank() }
        _uiState.update {
            if (it.raridade.isBlank() && raridadeEncontrada != null) {
                it.copy(fonteDados = descreverFonte(resultado), raridade = raridadeEncontrada, podeSalvar = true)
            } else {
                it.copy(fonteDados = descreverFonte(resultado))
            }
        }
    }

    private companion object {
        const val MIN_CARACTERES_COLECAO = 3
        const val ESPERA_DIGITACAO_COLECAO_MS = 250L
        const val ESPERA_DIGITACAO_NUMERO_MS = 700L
        const val MARGEM_RELOGIO_MS = 2_000L
    }
}

internal enum class CampoDigitado { NOME, RARIDADE }

/** A carta do catálogo trocaria algo que o usuário digitou: pede confirmação antes. */
data class SubstituicaoPendente(val carta: CardMatch, val trocas: List<String>)

/** "036/103" do item ou do catálogo, preferindo a numeração com o total. */
internal fun numeroCompleto(doItem: String?, doCatalogo: String?): String {
    val item = doItem?.trim().orEmpty()
    val catalogo = doCatalogo?.trim().orEmpty()
    return when {
        '/' in item -> item
        '/' in catalogo -> catalogo
        else -> item.ifBlank { catalogo }
    }
}

/** Trocas que a carta faria em campos digitados à mão (vazio = pode aplicar direto). */
internal fun conflitosComDigitados(estado: CardDetailUiState, carta: CardMatch, digitados: Set<CampoDigitado>): List<String> =
    buildList {
        if (CampoDigitado.NOME in digitados && estado.nome.isNotBlank() && !estado.nome.trim().equals(carta.name, ignoreCase = true)) {
            add("Nome: \"${estado.nome.trim()}\" → \"${carta.name}\"")
        }
        val raridade = carta.rarity?.takeIf { it.isNotBlank() }
        if (CampoDigitado.RARIDADE in digitados && estado.raridade.isNotBlank() && raridade != null &&
            !estado.raridade.trim().equals(raridade, ignoreCase = true)
        ) {
            add("Raridade: \"${estado.raridade.trim()}\" → \"$raridade\"")
        }
    }

/**
 * Preenche nome, coleção, número completo e raridade com a carta do catálogo. Preço, quantidade,
 * condição e SKU ficam como estão; os campos em [manter] (digitados à mão) também.
 */
internal fun preencherComCarta(estado: CardDetailUiState, carta: CardMatch, manter: Set<CampoDigitado>): CardDetailUiState =
    estado.copy(
        nome = if (CampoDigitado.NOME in manter && estado.nome.isNotBlank()) estado.nome else carta.name,
        nomeOriginal = carta.originalName,
        colecao = carta.setName ?: estado.colecao,
        colecaoId = carta.setId,
        numero = carta.fullNumber,
        raridade = if (CampoDigitado.RARIDADE in manter && estado.raridade.isNotBlank()) {
            estado.raridade
        } else {
            carta.rarity?.takeIf { it.isNotBlank() } ?: estado.raridade
        },
        identidade = CardIdentity(setName = carta.setName, setCode = carta.setCode, fullNumber = carta.fullNumber),
        cartaCatalogo = carta,
        sugestoesColecao = emptyList(),
        opcoesCarta = emptyList(),
        avisoBusca = null,
        podeSalvar = true,
    )

internal fun avisoSemCarta(numero: String, colecao: String?): String =
    "Nenhuma carta ${numero.trim()}" + (colecao?.let { " em \"$it\"" } ?: "") +
        " no catálogo do aparelho. Confira o número ou escolha a coleção na lista."

private fun descreverFonte(resultado: CardDataResult): String = buildString {
    append(resultado.cachedFrom?.let { "${resultado.source.label} (de ${it.label})" } ?: resultado.source.label)
    resultado.complementedBy?.let { append(" + ${it.label}") }
    if (resultado.stale) append(" · desatualizado")
}
