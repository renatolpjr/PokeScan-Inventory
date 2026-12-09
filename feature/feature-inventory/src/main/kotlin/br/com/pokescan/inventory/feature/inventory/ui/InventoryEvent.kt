package br.com.pokescan.inventory.feature.inventory.ui

import kotlinx.coroutines.channels.Channel

/**
 * Eventos únicos das telas do Inventário. A tela decide o que fazer pelo tipo, nunca pelo texto:
 * mudar uma mensagem não pode mudar a navegação.
 */
sealed interface InventoryEvent {
    /** Texto do snackbar. */
    val mensagem: String

    data class Mensagem(override val mensagem: String) : InventoryEvent

    /**
     * A carta aberta deixou de existir nesta tela: foi excluída, somada a outro item com o mesmo
     * SKU ou substituída pelo resultado do reprocessamento. O detalhe volta para a lista.
     */
    data class CartaRemovida(override val mensagem: String) : InventoryEvent

    /**
     * Reprocessada no detalhe: o resultado é um item novo ([novoItemId]) da mesma foto. O detalhe
     * troca para ele em vez de fechar.
     */
    data class CartaReprocessada(override val mensagem: String, val novoItemId: String) : InventoryEvent

    /** Carta marcada como revisada no detalhe: volta na hora para a tela anterior. */
    data class CartaRevisada(override val mensagem: String) : InventoryEvent

    /** A foto foi girada e gravada: o snackbar oferece reprocessar com a foto nova. */
    data class FotoGirada(override val mensagem: String) : InventoryEvent
}

/** Fila de eventos com buffer: o evento espera a tela voltar em vez de se perder. */
internal fun <T> eventChannel(): Channel<T> = Channel(Channel.BUFFERED)
