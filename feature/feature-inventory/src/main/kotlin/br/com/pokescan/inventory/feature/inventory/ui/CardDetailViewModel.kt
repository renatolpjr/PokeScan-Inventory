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
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRequest
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataResult
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import br.com.pokescan.inventory.domain.inventory.photo.RotateItemPhotoUseCase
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
    private val rotateItemPhotoUseCase: RotateItemPhotoUseCase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val itemId: String = checkNotNull(savedStateHandle["itemId"])

    /** Resultado do reprocessamento que abriu esta tela (mostrado uma vez no snackbar). */
    private val avisoInicial: String? = savedStateHandle["aviso"]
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
        avisoInicial?.let { _eventos.trySend(InventoryEvent.Mensagem(it)) }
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
            is CardDetailAction.GirarFoto -> girarFoto(action.graus)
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

    /**
     * Busca a carta pelo número depois de uma pausa na digitação. Total pela metade ("079/07") não
     * busca: com ele a busca acharia a carta errada e trocaria o campo no meio da digitação.
     * Sem total e sem coleção escolhida espera mais e só mostra as opções (não preenche sozinho).
     */
    private fun agendarBuscaCarta(esperaMs: Long = ESPERA_DIGITACAO_NUMERO_MS) {
        buscaCarta?.cancel()
        val estado = _uiState.value
        val digitacao = numeroDigitado(estado.numero)
        if (digitacao == NumeroDigitado.INVALIDO || digitacao == NumeroDigitado.TOTAL_INCOMPLETO) {
            _uiState.update { it.copy(avisoBusca = null, buscandoCarta = false) }
            return
        }
        val espera = if (digitacao == NumeroDigitado.SEM_TOTAL && estado.colecaoId == null) {
            maxOf(esperaMs, ESPERA_DIGITACAO_SEM_TOTAL_MS)
        } else {
            esperaMs
        }
        buscaCarta = viewModelScope.launch {
            delay(espera)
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
        // O usuário continuou digitando: o resultado é de um número que já mudou.
        if (_uiState.value.numero != estado.numero) return
        // Só preenche sozinho com número completo (total inteiro ou coleção escolhida na lista).
        val completo = estado.colecaoId != null || numeroDigitado(estado.numero) == NumeroDigitado.COMPLETO
        when {
            cartas.isEmpty() -> _uiState.update {
                it.copy(avisoBusca = avisoSemCarta(estado.numero, estado.colecao.takeIf { c -> c.isNotBlank() }))
            }
            cartas.size == 1 && completo -> aplicar(cartas.single())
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

    // ------------------------------------------------------------------ girar a foto

    /** Grava o giro no arquivo da foto (ou numa cópia, sem permissão de escrita) e oferece reprocessar. */
    fun girarFoto(graus: Int) {
        val item = itemOriginal ?: return
        viewModelScope.launch {
            val resultado = runCatching { rotateItemPhotoUseCase.execute(item.id, graus) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { PhotoRotationResult.Failed(it.message ?: "erro desconhecido") }
            when (resultado) {
                is PhotoRotationResult.Saved -> {
                    FotoRevisoes.marcarAlterada(resultado.uri)
                    _eventos.send(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA))
                }
                is PhotoRotationResult.SavedCopy -> {
                    FotoRevisoes.marcarAlterada(resultado.uri)
                    itemOriginal = itemOriginal?.copy(localPhotoUri = resultado.uri)
                    _uiState.update { it.copy(imagemUri = resultado.uri, temFoto = true) }
                    _eventos.send(InventoryEvent.FotoGirada(MENSAGEM_FOTO_GIRADA_COPIA))
                }
                is PhotoRotationResult.Failed ->
                    _eventos.send(InventoryEvent.Mensagem("Não foi possível girar a foto: ${resultado.reason}"))
            }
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
            val mensagem = MENSAGEM_REPROCESSADA + descreverReprocessamento(novo)
            if (novo != null) {
                // O reprocessamento cria um item novo da mesma foto: a tela abre ele no lugar (não fecha).
                _eventos.send(InventoryEvent.CartaReprocessada(mensagem, novo.id))
            } else {
                // Ainda na fila ou somada a um item igual: o item desta tela não existe mais.
                _eventos.send(InventoryEvent.CartaRemovida(mensagem))
            }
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
        viewModelScope.launch {
            if (salvar() == ResultadoSalvar.SALVO) _eventos.send(InventoryEvent.Mensagem("Alterações salvas com sucesso"))
        }
    }

    /** Grava o formulário. Erros e a mescla por SKU já mandam o evento; o sucesso fica com quem chamou. */
    private suspend fun salvar(marcarRevisada: Boolean = false): ResultadoSalvar {
        val original = itemOriginal ?: return ResultadoSalvar.FALHOU
        run {
            val estado = _uiState.value
            val quantidade = estado.quantidade.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val preco = parsePreco(estado.preco)
            if (estado.preco.isNotBlank() && preco == null) {
                _eventos.send(InventoryEvent.Mensagem("Preço inválido: use o formato 12,50 ou 1.234,56"))
                return ResultadoSalvar.FALHOU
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
                // O campo mostra "Nome (000/000)", mas o banco guarda só o nome (sem repetir a numeração).
                name = ItemNames.nameWithoutNumber(estado.nome, estado.numero),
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
            val idFinal = try {
                updateInventoryItemUseCase.execute(atualizado)
            } catch (erro: CancellationException) {
                throw erro
            } catch (erro: Exception) {
                _eventos.send(InventoryEvent.Mensagem("Não foi possível salvar: ${erro.message ?: "erro desconhecido"}"))
                return ResultadoSalvar.FALHOU
            }
            run {
                if (idFinal != original.id) {
                    // SKU igual a outro item do lote: o estoque foi somado nele e este item deixou de existir.
                    // "Marcar revisado" marca o item que ficou (antes de sair da tela).
                    if (marcarRevisada) {
                        runCatching { markItemReviewedUseCase.execute(idFinal) }
                            .onFailure { if (it is CancellationException) throw it }
                    }
                    _eventos.send(InventoryEvent.CartaRemovida(MENSAGEM_MESCLADA))
                    return ResultadoSalvar.MESCLADO
                }
                // Total digitado ("036/103") numa coleção sem total no catálogo (PokéWallet):
                // a coleção aprende, para as próximas cartas e para o código do MYP. É correção
                // manual: troca também um total aprendido errado de uma leitura (071 lido 070).
                val numeroMudou = estado.numero.trim() != original.cardNumber?.trim().orEmpty()
                val idCatalogo = escolhida?.tcgdexId
                    ?: original.tcgdexId.takeIf { numeroMudou && it.isNotBlank() && !it.startsWith(UNIDENTIFIED_ID) }
                idCatalogo?.let { id ->
                    CardNumberInput.parse(estado.numero)?.second?.trimStart('0')?.toIntOrNull()?.let { total ->
                        runCatching {
                            upsertScannedCardUseCase.learnPrintedTotal(id, escolhida?.language ?: idiomaCatalogo, total, replace = true)
                        }.onFailure { if (it is CancellationException) throw it }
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
            }
        }
        return ResultadoSalvar.SALVO
    }

    /**
     * Marca como revisada e volta para a tela anterior ([InventoryEvent.CartaRevisada]). Alterações
     * ainda não salvas no formulário são salvas antes, para não se perderem ao sair; se o salvamento
     * falhar (ex.: preço inválido), a tela fica aberta com o aviso.
     */
    fun marcarRevisado() {
        viewModelScope.launch {
            if (_uiState.value.podeSalvar) {
                when (salvar(marcarRevisada = true)) {
                    ResultadoSalvar.SALVO -> Unit
                    // Mesclada em outro item: o salvar já marcou o item que ficou e voltou para a lista.
                    // Falhou (aviso na tela): não marca e fica na tela.
                    ResultadoSalvar.MESCLADO, ResultadoSalvar.FALHOU -> return@launch
                }
            }
            val resultado = runCatching { markItemReviewedUseCase.execute(itemId) }
                .onFailure { if (it is CancellationException) throw it }
            if (resultado.isFailure) {
                _eventos.send(InventoryEvent.Mensagem("Não foi possível marcar como revisada."))
                return@launch
            }
            // Revisar troca o SKU provisório pelo dos dados da carta; cópia igual do lote soma o estoque.
            val ficou = resultado.getOrNull() ?: itemId
            val sku = getInventoryItemByIdUseCase.execute(ficou)?.sku ?: _uiState.value.sku
            _uiState.update { it.copy(reviewStatus = ReviewStatus.CONFIRMED, sugestao = null, podeSalvar = false, sku = sku) }
            _eventos.send(InventoryEvent.CartaRevisada(if (ficou == itemId) MENSAGEM_REVISADA else MENSAGEM_REVISADA_SOMADA))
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

    private enum class ResultadoSalvar { SALVO, MESCLADO, FALHOU }

    private companion object {
        const val MIN_CARACTERES_COLECAO = 3
        const val ESPERA_DIGITACAO_COLECAO_MS = 250L
        const val ESPERA_DIGITACAO_NUMERO_MS = 700L
        const val ESPERA_DIGITACAO_SEM_TOTAL_MS = 1_500L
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

/** Situação do número enquanto é digitado no detalhe. */
internal enum class NumeroDigitado { INVALIDO, SEM_TOTAL, TOTAL_INCOMPLETO, COMPLETO }

/**
 * "079/071" e "41/86" = completo; "079/07" e "079/" = total pela metade (o total impresso tem pelo
 * menos tantos dígitos quanto o número); "79" = sem total; "TG05/TG30" = completo.
 */
internal fun numeroDigitado(texto: String): NumeroDigitado {
    if (texto.trim().endsWith("/") || texto.trim().endsWith("|")) {
        return if (CardNumberInput.isSearchable(texto.trim().dropLast(1))) NumeroDigitado.TOTAL_INCOMPLETO else NumeroDigitado.INVALIDO
    }
    val (numero, total) = CardNumberInput.parse(texto) ?: return NumeroDigitado.INVALIDO
    if (total == null) return NumeroDigitado.SEM_TOTAL
    val digitosNumero = numero.count { it.isDigit() }
    val digitosTotal = total.count { it.isDigit() }
    return if (digitosTotal >= digitosNumero) NumeroDigitado.COMPLETO else NumeroDigitado.TOTAL_INCOMPLETO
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
