package br.com.pokescan.inventory.data.inventory.repository

import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.entity.ScannedCardItemEntity
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import androidx.room.withTransaction
import javax.inject.Inject

class RoomInventoryRepository @Inject constructor(
    private val database: PokeScanDatabase,
    private val batchDao: BatchDao,
    private val itemDao: ScannedCardItemDao,
) : InventoryRepository {

    override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem) {
        database.withTransaction {
            itemDao.upsertSummingStock(
                id = item.id,
                batchId = item.batchId,
                tcgdexId = item.tcgdexId,
                sku = item.sku,
                skuManuallyEdited = if (item.skuManuallyEdited) 1 else 0,
                name = item.name,
                expansion = item.expansion,
                cardNumber = item.cardNumber,
                rarity = item.rarity,
                tcgdexImageUrl = item.tcgdexImageUrl,
                language = item.language,
                languageCode = item.languageCode,
                condition = item.condition.name,
                cardVersion = item.cardVersion.name,
                stock = item.stock,
                price = item.price,
                costPrice = item.costPrice,
                localPhotoUri = item.localPhotoUri,
                confidenceScore = item.confidenceScore,
                reviewStatus = item.reviewStatus.name,
                createdAt = item.createdAt,
                updatedAt = item.updatedAt,
            )
            val total = itemDao.sumStockByBatch(item.batchId)
            batchDao.updateTotalItems(item.batchId, total)
        }
    }
}
