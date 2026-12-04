package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull

/** Início da mensagem de reprocessamento no detalhe (a tela volta ao Inventário depois dela). */
internal const val MENSAGEM_REPROCESSADA = "Reprocessada: "

/**
 * Espera o item novo da mesma foto (o reprocessamento apaga o antigo e devolve a foto à fila).
 * null = ainda na fila depois de [timeoutMs], ou somado a um item igual já existente.
 */
internal suspend fun aguardarReprocessamento(
    observeItems: ObserveInventoryItemsUseCase,
    fotoUri: String,
    desde: Long,
    timeoutMs: Long = 120_000L,
): ScannedCardItem? = withTimeoutOrNull(timeoutMs) {
    observeItems.execute()
        .mapNotNull { itens -> itens.firstOrNull { it.localPhotoUri == fotoUri && it.createdAt >= desde } }
        .first()
}

/** Texto do snackbar com o resultado do reprocessamento. */
internal fun descreverReprocessamento(item: ScannedCardItem?): String {
    if (item == null) return "a foto está na fila de reconhecimento; o resultado aparece no Inventário."
    val carta = listOfNotNull(item.name, item.cardNumber).joinToString(" ")
    return when (item.reviewStatus) {
        ReviewStatus.UNIDENTIFIED -> "não identificada (veja a aba \"Não identificadas\")."
        ReviewStatus.AUTO_APPROVED, ReviewStatus.CONFIRMED -> "$carta (${item.confidenceScore}%), aprovada."
        ReviewStatus.NEEDS_REVIEW -> "$carta (${item.confidenceScore}%), para revisão."
    }
}
