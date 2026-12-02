package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveInventoryBatchesUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    fun execute() = repository.observeBatches()
}

class ObserveInventoryItemsUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    fun execute() = repository.observeAllItems()
}

class ObservePendingReviewItemsUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    fun execute(): Flow<List<ScannedCardItem>> = repository.observePendingReviewItems()
}

class GetInventoryItemByIdUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(itemId: String): ScannedCardItem? = repository.getItemById(itemId)
}

class UpdateInventoryItemUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
) {
    /** Retorna o id do item que permanece (pode mudar se houver mescla por SKU igual). */
    suspend fun execute(item: ScannedCardItem): String {
        val sku = recomputeSku(item, buildSkuUseCase)
        return repository.updateItemMergingDuplicates(item.copy(sku = sku, updatedAt = clockProvider.now()))
    }
}

/**
 * Recalcula o SKU determinístico quando a carta está identificada e o SKU não foi
 * editado à mão. Itens não identificados mantêm o SKU provisório (único por foto).
 */
internal fun recomputeSku(item: ScannedCardItem, buildSkuUseCase: BuildSkuUseCase): String {
    val identified = item.reviewStatus == ReviewStatus.AUTO_APPROVED || item.reviewStatus == ReviewStatus.CONFIRMED
    if (item.skuManuallyEdited || !identified || item.tcgdexId.startsWith(UNIDENTIFIED_ID)) return item.sku
    return buildSkuUseCase.execute(
        tcgdexId = item.tcgdexId,
        languageCode = item.languageCode,
        cardVersion = item.cardVersion,
        condition = item.condition,
        skuManuallyEdited = false,
        currentSku = item.sku,
    )
}

const val UNIDENTIFIED_ID = "UNIDENTIFIED"

class MarkItemReviewedUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
) {
    suspend fun execute(itemId: String) {
        repository.markItemAsReviewed(itemId, clockProvider.now())
    }
}

class ConfirmItemWithCandidateUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
) {
    /** Retorna o id do item que permanece (pode mudar se houver mescla por SKU igual). */
    suspend fun execute(item: ScannedCardItem, candidate: ReviewCandidateOption): String {
        val confirmed = item.copy(
            tcgdexId = candidate.tcgdexId,
            name = candidate.nome,
            cardNumber = candidate.numero,
            expansion = candidate.colecao,
            rarity = candidate.raridade,
            tcgdexImageUrl = candidate.imagemUrl,
            reviewStatus = ReviewStatus.CONFIRMED,
            updatedAt = clockProvider.now(),
        )
        // O SKU provisório (por foto) passa a ser o SKU determinístico da carta confirmada.
        return repository.updateItemMergingDuplicates(
            confirmed.copy(sku = recomputeSku(confirmed, buildSkuUseCase)),
        )
    }
}

class DeleteInventoryItemUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(itemId: String) {
        repository.deleteItem(itemId)
    }
}

class ListReviewCandidatesUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(itemId: String): List<ReviewCandidateOption> {
        return repository.listReviewCandidates(itemId = itemId)
    }
}
