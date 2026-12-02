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
) {
    suspend fun execute(item: ScannedCardItem) {
        repository.updateItem(item.copy(updatedAt = clockProvider.now()))
    }
}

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
) {
    suspend fun execute(item: ScannedCardItem, candidate: ReviewCandidateOption) {
        repository.updateItem(
            item.copy(
                tcgdexId = candidate.tcgdexId,
                name = candidate.nome,
                cardNumber = candidate.numero,
                expansion = candidate.colecao,
                rarity = candidate.raridade,
                tcgdexImageUrl = candidate.imagemUrl,
                reviewStatus = ReviewStatus.CONFIRMED,
                updatedAt = clockProvider.now(),
            ),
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
