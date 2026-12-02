package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.ScannedCardItem
import javax.inject.Inject

interface InventoryRepository {
    suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem)
}

class UpsertScannedCardUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(item: ScannedCardItem) {
        repository.upsertScannedCardAndRefreshBatch(item)
    }
}
