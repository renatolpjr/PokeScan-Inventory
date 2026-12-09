package br.com.pokescan.inventory.data.inventory.repository

import androidx.room.withTransaction
import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.RecognitionCandidateDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.dao.upsertSummingStock
import br.com.pokescan.inventory.core.database.entity.RecognitionCandidateEntity
import br.com.pokescan.inventory.core.database.entity.ScannedCardItemEntity
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.ReviewCandidateOption
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.domain.inventory.naming.LatinScript
import br.com.pokescan.inventory.domain.inventory.naming.SetNames
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

class RoomInventoryRepository @Inject constructor(
    private val database: PokeScanDatabase,
    private val batchDao: BatchDao,
    private val itemDao: ScannedCardItemDao,
    private val candidateDao: RecognitionCandidateDao,
    private val catalogDao: CatalogDao,
    private val latinNames: LatinNameResolver,
) : InventoryRepository {

    override suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String {
        val item = withLatinName(item)
        return database.withTransaction {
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
                recognitionIssue = item.recognitionIssue?.encode(),
                originalName = item.originalName,
            )
            refreshBatchCounters(item.batchId)
            itemDao.getIdByBatchAndSku(item.batchId, item.sku) ?: item.id
        }
    }

    override suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>) {
        if (candidateIds.isEmpty()) return
        database.withTransaction {
            val itemId = itemDao.getIdByBatchAndSku(batchId, sku) ?: return@withTransaction
            candidateDao.deleteByItemId(itemId)
            val rows = candidateIds.distinct().mapIndexed { index, tcgdexId ->
                RecognitionCandidateEntity(
                    id = UUID.randomUUID().toString(),
                    itemId = itemId,
                    tcgdexId = tcgdexId,
                    score = 1.0 - index * 0.01,
                    ocrScore = 1.0 - index * 0.01,
                    visualScore = null,
                    rank = index + 1,
                    source = "ENGINE_TOP",
                )
            }
            candidateDao.upsert(rows)
        }
    }

    override fun observeBatches(): Flow<List<InventoryBatch>> {
        return batchDao.observeBatchesWithCount().map { rows ->
            rows.map { row ->
                InventoryBatch(
                    id = row.id,
                    name = row.name,
                    status = BatchStatus.valueOf(row.status),
                    sourceType = SourceType.CAMERA,
                    totalItems = row.totalItems,
                    reviewedItems = row.reviewedItems,
                    notes = null,
                    createdAt = row.createdAt,
                    updatedAt = row.createdAt,
                )
            }
        }
    }

    override fun observeAllItems(): Flow<List<ScannedCardItem>> =
        itemDao.observeAllItems().map { items -> items.map { it.toDomain() } }

    override fun observePendingReviewItems(): Flow<List<ScannedCardItem>> =
        itemDao.observePendingReviewItems().map { items -> items.map { it.toDomain() } }

    override suspend fun getItemById(itemId: String): ScannedCardItem? = itemDao.getById(itemId)?.toDomain()

    override suspend fun updateItem(item: ScannedCardItem) {
        val item = withLatinName(item)
        database.withTransaction {
            itemDao.updateById(
                id = item.id,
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
                updatedAt = item.updatedAt,
                // Confirmada pelo usuário: o motivo da revisão deixa de valer.
                recognitionIssue = item.recognitionIssue
                    ?.takeIf { item.reviewStatus != ReviewStatus.CONFIRMED }
                    ?.encode(),
                priceFromMarket = if (item.priceFromMarket) 1 else 0,
                originalName = item.originalName,
            )
            refreshBatchCounters(item.batchId)
        }
    }

    override suspend fun markItemAsReviewed(itemId: String, updatedAt: Long) {
        database.withTransaction {
            val item = itemDao.getById(itemId) ?: return@withTransaction
            itemDao.markAsConfirmed(itemId, updatedAt)
            refreshBatchCounters(item.batchId)
        }
    }

    override suspend fun deleteItem(itemId: String) {
        database.withTransaction {
            val item = itemDao.getById(itemId) ?: return@withTransaction
            candidateDao.deleteByItemId(itemId)
            itemDao.deleteById(itemId)
            refreshBatchCounters(item.batchId)
        }
    }

    override suspend fun batchName(batchId: String): String? = batchDao.getById(batchId)?.name

    override suspend fun updateItemPhoto(itemId: String, photoUri: String) {
        itemDao.updatePhotoUri(itemId, photoUri)
    }

    override suspend fun listItemsSnapshot(): List<ScannedCardItem> = itemDao.listAll().map { it.toDomain() }

    override suspend fun listReviewCandidates(itemId: String, language: String): List<ReviewCandidateOption> {
        val ranked = candidateDao.findByItemId(itemId)
        if (ranked.isEmpty()) return emptyList()
        val orderedIds = ranked.map { it.tcgdexId }
        val byId = catalogDao.findCardsByIds(orderedIds, language).associateBy { it.id }
        return orderedIds.mapNotNull { tcgdexId ->
            byId[tcgdexId]?.let { card -> card.toOption(language) }
        }
    }

    override suspend fun findCatalogCard(tcgdexId: String, language: String): ReviewCandidateOption? =
        catalogDao.findCardsByIds(listOf(tcgdexId), language).firstOrNull()?.toOption(language)

    /** Carta do catálogo com a numeração completa ("036/103") e o nome da coleção. */
    private suspend fun br.com.pokescan.inventory.core.database.entity.CatalogCardEntity.toOption(language: String): ReviewCandidateOption {
        val set = catalogDao.findSetInAllLanguages(setId).firstOrNull { it.lang == language }
        return ReviewCandidateOption(
            tcgdexId = id,
            nome = latinNameOf(this),
            nomeOriginal = name.takeIf { LatinScript.needsLatin(it) },
            numero = CardIdentity.fullNumber(localId, set?.printedTotal, CatalogSources.isPokeWallet(setId)) ?: localId,
            colecao = SetNames.latin(setId, set?.name ?: setName, latinNames),
            raridade = rarity,
            imagemUrl = CatalogSources.lowResImage(imageBase),
        )
    }


    override suspend fun learnPrintedTotal(
        tcgdexId: String,
        language: String,
        printedTotal: Int,
        replace: Boolean,
    ): Boolean {
        val card = catalogDao.findCardsByIds(listOf(tcgdexId), language).firstOrNull() ?: return false
        // Só coleções da PokéWallet: as da TCGdex já trazem o total oficial.
        if (!CatalogSources.isPokeWallet(card.setId)) return false
        val set = catalogDao.findSetInAllLanguages(card.setId).firstOrNull { it.lang == language } ?: return false
        // Leitura absurda (maior que a coleção inteira) não ensina nada.
        if (printedTotal <= 0 || printedTotal > (set.total ?: Int.MAX_VALUE)) return false
        val previous = set.printedTotal
        if (previous == null) return catalogDao.fillPrintedTotal(card.setId, language, printedTotal) > 0
        // Já aprendido: só a correção manual troca (o rodapé lido pode ter errado um dígito, 071 → 070).
        if (!replace || previous == printedTotal) return false
        database.withTransaction {
            catalogDao.replacePrintedTotal(card.setId, language, printedTotal)
            // Itens já gravados com o total errado ("012/070") passam a mostrar o certo ("012/071").
            val now = System.currentTimeMillis()
            itemDao.findFullNumbersInSet(card.setId).forEach { item ->
                CardIdentity.replaceTotal(item.cardNumber, previous, printedTotal)?.let { itemDao.updateCardNumber(item.id, it, now) }
            }
        }
        return true
    }

    override suspend fun learnRarity(tcgdexId: String, language: String, rarity: String): Boolean {
        val value = rarity.trim().takeIf { it.isNotEmpty() } ?: return false
        return catalogDao.fillRarity(tcgdexId, language, value) > 0
    }
    override suspend fun cardIdentity(tcgdexId: String, language: String): CardIdentity? {
        val cards = catalogDao.findCardInAllLanguages(tcgdexId)
        if (cards.isEmpty()) return null
        val card = cards.firstOrNull { it.lang == language } ?: cards.first()
        val sets = catalogDao.findSetInAllLanguages(card.setId)
        val set = sets.firstOrNull { it.lang == card.lang } ?: sets.firstOrNull()
        val printedTotal = set?.printedTotal ?: sets.firstNotNullOfOrNull { it.printedTotal }
        val code = sets.firstNotNullOfOrNull { it.printedCode?.takeIf(String::isNotBlank) }
            ?: catalogDao.findPrintedCodeFromMap(card.setId)
        return CardIdentity(
            setName = SetNames.latin(card.setId, set?.name ?: card.setName, latinNames),
            setCode = code?.uppercase(),
            fullNumber = CardIdentity.fullNumber(card.localId, printedTotal, CatalogSources.isPokeWallet(card.setId)),
        )
    }

    override suspend fun updateItemMergingDuplicates(item: ScannedCardItem): String = database.withTransaction {
        val existingId = itemDao.getIdByBatchAndSku(item.batchId, item.sku)
        val existing = existingId?.takeIf { it != item.id }?.let { itemDao.getById(it)?.toDomain() }
        if (existing == null) {
            updateItem(item)
            return@withTransaction item.id
        }
        // Mesmo SKU no mesmo lote: soma o estoque no item existente e remove o atual.
        val merged = existing.copy(
            stock = existing.stock + item.stock,
            price = existing.price ?: item.price,
            costPrice = existing.costPrice ?: item.costPrice,
            reviewStatus = if (item.reviewStatus == ReviewStatus.CONFIRMED) ReviewStatus.CONFIRMED else existing.reviewStatus,
            updatedAt = item.updatedAt,
        )
        candidateDao.deleteByItemId(item.id)
        itemDao.deleteById(item.id)
        updateItem(merged)
        existing.id
    }

    /**
     * Nome principal sempre em letras latinas; o impresso em ideogramas vai para `originalName`
     * (regra em [ItemNames], com o nome latino calculado na sincronização do catálogo).
     */
    private suspend fun withLatinName(item: ScannedCardItem): ScannedCardItem {
        val cards = catalogDao.findCardInAllLanguages(item.tcgdexId)
        val card = cards.firstOrNull { it.lang == item.languageCode } ?: cards.firstOrNull()
        val normalized = ItemNames.normalize(item, card?.name, card?.let(::latinNameOf), latinNames)
        // Coleção também sempre em letras: o reconhecimento grava o nome do catálogo da carta (ja/zh).
        return normalized.copy(expansion = SetNames.latin(card?.setId, normalized.expansion, latinNames))
    }

    private fun latinNameOf(card: br.com.pokescan.inventory.core.database.entity.CatalogCardEntity): String = when {
        CatalogSources.isPokeWallet(card.id) -> CatalogSources.cleanPokeWalletName(card.name)
        !card.latinName.isNullOrBlank() -> card.latinName!!
        else -> latinNames.latinOrSelf(card.name)
    }

    private suspend fun refreshBatchCounters(batchId: String) {
        val total = itemDao.sumStockByBatch(batchId)
        val reviewed = itemDao.countConfirmedByBatch(batchId)
        batchDao.updateTotalItems(batchId, total)
        batchDao.updateReviewedItems(batchId, reviewed)
    }

    private fun ScannedCardItemEntity.toDomain(): ScannedCardItem {
        return ScannedCardItem(
            id = id,
            batchId = batchId,
            tcgdexId = tcgdexId,
            sku = sku,
            skuManuallyEdited = skuManuallyEdited == 1,
            name = name,
            expansion = expansion,
            cardNumber = cardNumber,
            rarity = rarity,
            tcgdexImageUrl = tcgdexImageUrl,
            language = language,
            languageCode = languageCode,
            condition = Condition.valueOf(condition),
            cardVersion = CardVersion.valueOf(cardVersion),
            stock = stock,
            price = price,
            costPrice = costPrice,
            localPhotoUri = localPhotoUri,
            confidenceScore = confidenceScore,
            reviewStatus = ReviewStatus.valueOf(reviewStatus),
            createdAt = createdAt,
            updatedAt = updatedAt,
            recognitionIssue = RecognitionDiagnosis.decode(recognitionIssue),
            priceFromMarket = priceFromMarket == 1,
            originalName = originalName,
        )
    }
}
