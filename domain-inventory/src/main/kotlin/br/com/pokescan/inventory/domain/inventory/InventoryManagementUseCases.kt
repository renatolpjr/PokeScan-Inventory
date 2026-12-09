package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.photos.ItemPhotoOrganizer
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

class GetCardIdentityUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(item: ScannedCardItem): CardIdentity? =
        if (item.tcgdexId.isBlank() || item.tcgdexId == UNIDENTIFIED_ID) null
        else repository.cardIdentity(item.tcgdexId, item.languageCode)
}

class UpdateInventoryItemUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
    private val photoOrganizer: ItemPhotoOrganizer = ItemPhotoOrganizer.NONE,
) {
    /**
     * Retorna o id do item que permanece (pode mudar se houver mescla por SKU igual).
     * Se o SKU mudou, a foto na pasta do lote é renomeada junto.
     */
    suspend fun execute(item: ScannedCardItem): String {
        val sku = recomputeSku(item, buildSkuUseCase)
        val updated = item.copy(sku = sku, updatedAt = clockProvider.now())
        val remainingId = repository.updateItemMergingDuplicates(updated)
        photoOrganizer.organizeAfterSave(updated, remainingId)
        return remainingId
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
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
    private val photoOrganizer: ItemPhotoOrganizer = ItemPhotoOrganizer.NONE,
) {
    /**
     * Marca como revisada e troca o SKU provisório (por foto, "-P…") ou desatualizado pelo SKU dos
     * dados da carta. Se outro item do mesmo lote já tem esse SKU, o estoque é somado nele.
     * Depois leva a foto para a pasta do lote com o SKU no nome.
     * Retorna o id do item que permanece.
     */
    suspend fun execute(itemId: String): String {
        val now = clockProvider.now()
        val item = repository.getItemById(itemId)
        val confirmed = item?.copy(reviewStatus = ReviewStatus.CONFIRMED, updatedAt = now)
        val sku = confirmed?.let { recomputeSku(it, buildSkuUseCase) }
        if (confirmed == null || sku == item.sku) {
            repository.markItemAsReviewed(itemId, now)
            photoOrganizer.organizeItem(itemId)
            return itemId
        }
        val updated = confirmed.copy(sku = sku!!)
        val remainingId = repository.updateItemMergingDuplicates(updated)
        photoOrganizer.organizeAfterSave(updated, remainingId)
        return remainingId
    }
}

/**
 * SKU sempre de acordo com os dados da carta: itens aprovados ou revisados com SKU provisório ou
 * desatualizado (ex.: revisados antes desta regra) recebem o SKU calculado; cópia igual do mesmo
 * lote é somada. Não mexe em SKU editado à mão, nem em itens pendentes ou não identificados (estes
 * mantêm o SKU único por foto até serem revisados).
 */
class NormalizeSkusUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
) {
    data class Summary(val ajustados: Int, val somados: Int)

    suspend fun execute(): Summary {
        var ajustados = 0
        var somados = 0
        // Um por vez, relendo do banco: uma mescla anterior pode ter removido o item da lista.
        for (id in repository.listItemsSnapshot().map { it.id }) {
            val item = repository.getItemById(id) ?: continue
            val sku = recomputeSku(item, buildSkuUseCase)
            if (sku == item.sku) continue
            val ficou = repository.updateItemMergingDuplicates(item.copy(sku = sku))
            if (ficou == item.id) ajustados++ else somados++
        }
        return Summary(ajustados, somados)
    }
}

class ConfirmItemWithCandidateUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
    private val buildSkuUseCase: BuildSkuUseCase = BuildSkuUseCase(),
    private val photoOrganizer: ItemPhotoOrganizer = ItemPhotoOrganizer.NONE,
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
        val withSku = confirmed.copy(sku = recomputeSku(confirmed, buildSkuUseCase))
        val remainingId = repository.updateItemMergingDuplicates(withSku)
        // Carta confirmada: a foto vai para a pasta do lote com o SKU no nome.
        photoOrganizer.organizeAfterSave(withSku, remainingId)
        return remainingId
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
    suspend fun execute(itemId: String, language: String = "pt"): List<ReviewCandidateOption> {
        return repository.listReviewCandidates(itemId = itemId, language = language)
    }
}

/** Devolve fotos à fila de reconhecimento de um lote (implementado sobre AppendEntriesToBatchUseCase). */
fun interface PhotoRequeuer {
    suspend fun requeue(batchId: String, uris: List<String>)
}

/** Ações do modo de seleção do Inventário. Retornam quantos itens foram afetados. */
class InventoryBulkActionsUseCase @Inject constructor(
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
    private val photoRequeuer: PhotoRequeuer,
    private val photoOrganizer: ItemPhotoOrganizer = ItemPhotoOrganizer.NONE,
) {
    suspend fun markReviewed(itemIds: Collection<String>): Int {
        val now = clockProvider.now()
        itemIds.forEach {
            repository.markItemAsReviewed(it, now)
            photoOrganizer.organizeItem(it)
        }
        return itemIds.size
    }

    suspend fun delete(itemIds: Collection<String>): Int {
        itemIds.forEach { repository.deleteItem(it) }
        return itemIds.size
    }

    /** Altera a condição; o SKU é recalculado (e itens que passam a ter o mesmo SKU são mesclados). */
    suspend fun changeCondition(itemIds: Collection<String>, condition: br.com.pokescan.inventory.core.model.Condition): Int {
        val update = UpdateInventoryItemUseCase(repository, clockProvider, photoOrganizer = photoOrganizer)
        var count = 0
        itemIds.forEach { id ->
            val item = repository.getItemById(id) ?: return@forEach
            update.execute(item.copy(condition = condition))
            count++
        }
        return count
    }

    /**
     * Reprocessa: remove o item e devolve a foto à fila do mesmo lote, para ser reconhecida de novo
     * (ex.: depois que o catálogo terminou de sincronizar). Itens sem foto são ignorados.
     */
    suspend fun reprocess(itemIds: Collection<String>): Int {
        val items = itemIds.mapNotNull { repository.getItemById(it) }.filter { !it.localPhotoUri.isNullOrBlank() }
        items.groupBy { it.batchId }.forEach { (batchId, batchItems) ->
            batchItems.forEach { repository.deleteItem(it.id) }
            photoRequeuer.requeue(batchId, batchItems.mapNotNull { it.localPhotoUri })
        }
        return items.size
    }
}
