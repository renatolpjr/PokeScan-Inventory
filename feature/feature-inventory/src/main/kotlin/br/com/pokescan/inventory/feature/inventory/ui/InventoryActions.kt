package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.SetSuggestion

/** Tudo o que a lista do Inventário pode pedir ao [InventoryViewModel]. */
sealed interface InventoryAction {
    data class SelecionarAba(val tab: InventoryTab) : InventoryAction
    data class Buscar(val texto: String) : InventoryAction
    data class FiltrarIdioma(val idioma: String?) : InventoryAction
    data class FiltrarColecao(val colecao: String?) : InventoryAction
    data class Agrupar(val agrupamento: InventoryGrouping) : InventoryAction
    data object LimparFiltros : InventoryAction
    data object AlternarModoSelecao : InventoryAction
    data object LimparSelecao : InventoryAction
    data class AlternarItem(val itemId: String) : InventoryAction
    data object SelecionarTodosVisiveis : InventoryAction
    data object MarcarSelecionadosRevisados : InventoryAction
    data object ExcluirSelecionados : InventoryAction
    data object ReprocessarSelecionados : InventoryAction
    data class AlterarCondicaoSelecionados(val condicao: Condition) : InventoryAction
    data object ReprocessarTodasNaoIdentificadas : InventoryAction
    data object ExcluirTodasNaoIdentificadas : InventoryAction
}

/** Ações da tela de detalhe/edição da carta ([CardDetailViewModel]). */
sealed interface CardDetailAction {
    data class AtualizarNome(val valor: String) : CardDetailAction
    data class AtualizarColecao(val valor: String) : CardDetailAction
    data class EscolherColecao(val colecao: SetSuggestion) : CardDetailAction
    data object FecharSugestoesColecao : CardDetailAction
    data class AtualizarNumero(val valor: String) : CardDetailAction
    data class AtualizarRaridade(val valor: String) : CardDetailAction
    data class AtualizarIdioma(val valor: String) : CardDetailAction
    data class AtualizarCondicao(val valor: String) : CardDetailAction
    data class AtualizarQuantidade(val valor: String) : CardDetailAction
    data class AtualizarSku(val valor: String) : CardDetailAction
    data class AtualizarPreco(val valor: String) : CardDetailAction
    data class EscolherCarta(val carta: CardMatch) : CardDetailAction
    data object DescartarOpcoesCarta : CardDetailAction
    data class ResponderSubstituicao(val substituir: Boolean) : CardDetailAction
    data object Reprocessar : CardDetailAction
    /** Grava o giro (graus no sentido horário) no arquivo da foto. */
    data class GirarFoto(val graus: Int) : CardDetailAction
    data object Salvar : CardDetailAction
    data object MarcarRevisado : CardDetailAction
    data object Excluir : CardDetailAction
}

/** Ações da revisão rápida ([QuickReviewViewModel]). */
sealed interface QuickReviewAction {
    data class IrPara(val posicao: Int) : QuickReviewAction
    data class Confirmar(val candidato: CandidatoRapidoUi) : QuickReviewAction
    data object RejeitarEEditar : QuickReviewAction
    data object Pular : QuickReviewAction
    data object ExcluirAtual : QuickReviewAction
    data object ReprocessarAtual : QuickReviewAction
    data class GirarFoto(val itemId: String, val graus: Int) : QuickReviewAction
}
