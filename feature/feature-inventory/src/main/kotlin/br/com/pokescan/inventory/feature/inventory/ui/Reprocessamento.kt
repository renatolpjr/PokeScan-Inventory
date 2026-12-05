package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.ObserveInventoryItemsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull

/** Início da mensagem com o resultado do reprocessamento. */
internal const val MENSAGEM_REPROCESSADA = "Reprocessada: "

/**
 * Espera o item novo da mesma foto (o reprocessamento apaga o antigo e devolve a foto à fila).
 * null = ainda na fila depois de [timeoutMs], ou somado a um item igual já existente.
 */
internal suspend fun aguardarReprocessamento(
    observeItems: ObserveInventoryItemsUseCase,
    fotoUri: String,
    desde: Long,
    loteId: String? = null,
    timeoutMs: Long = 120_000L,
): ScannedCardItem? = withTimeoutOrNull(timeoutMs) {
    observeItems.execute()
        .mapNotNull { itens -> itemReprocessado(itens, fotoUri, desde, loteId) }
        .first()
}

/**
 * O item novo da foto. Se a carta foi reconhecida, a foto pode já ter sido levada para a pasta
 * do lote com o SKU no nome (URI nova): nesse caso vale o primeiro item novo do mesmo lote.
 */
internal fun itemReprocessado(
    itens: List<ScannedCardItem>,
    fotoUri: String,
    desde: Long,
    loteId: String?,
): ScannedCardItem? {
    val novos = itens.filter { it.createdAt >= desde }
    return novos.firstOrNull { it.localPhotoUri == fotoUri }
        ?: loteId?.let { lote -> novos.filter { it.batchId == lote }.minByOrNull { it.createdAt } }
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
