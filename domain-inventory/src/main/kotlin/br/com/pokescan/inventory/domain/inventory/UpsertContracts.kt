package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.InventoryBatch
import br.com.pokescan.inventory.core.model.ScannedCardItem
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

data class ReviewCandidateOption(
    val tcgdexId: String,
    val nome: String,
    val numero: String?,
    val colecao: String?,
    val raridade: String?,
    val imagemUrl: String?,
    /** Nome impresso em ideogramas/kana quando [nome] é a versão latina (cartas japonesas/chinesas). */
    val nomeOriginal: String? = null,
)

interface InventoryRepository {
    suspend fun upsertScannedCardAndRefreshBatch(item: ScannedCardItem): String
    suspend fun saveRecognitionCandidates(batchId: String, sku: String, candidateIds: List<String>)

    fun observeBatches(): Flow<List<InventoryBatch>>
    fun observeAllItems(): Flow<List<ScannedCardItem>>
    fun observePendingReviewItems(): Flow<List<ScannedCardItem>>

    suspend fun getItemById(itemId: String): ScannedCardItem?
    suspend fun updateItem(item: ScannedCardItem)
    suspend fun markItemAsReviewed(itemId: String, updatedAt: Long)
    suspend fun deleteItem(itemId: String)

    suspend fun listItemsSnapshot(): List<ScannedCardItem>
    suspend fun listReviewCandidates(itemId: String, language: String = "pt"): List<ReviewCandidateOption>

    /** Dados oficiais da carta no cache local do catálogo (null se ainda não sincronizado). */
    suspend fun findCatalogCard(tcgdexId: String, language: String): ReviewCandidateOption? = null

    /** Coleção, sigla e numeração completa da carta pelo catálogo local (null se fora dele). */
    suspend fun cardIdentity(tcgdexId: String, language: String): CardIdentity? = null

    /**
     * Total impresso lido no rodapé de uma carta de coleção sem total no catálogo (PokéWallet):
     * grava na coleção, para a numeração completa e o código do MYP. true se gravou.
     * [replace] = correção manual: troca o total já aprendido (e o dos itens já gravados com ele).
     */
    suspend fun learnPrintedTotal(tcgdexId: String, language: String, printedTotal: Int, replace: Boolean = false): Boolean =
        false

    /** Raridade impressa lida no rodapé, gravada no catálogo se ele não tiver. */
    suspend fun learnRarity(tcgdexId: String, language: String, rarity: String): Boolean = false

    /**
     * Atualiza o item. Se o novo SKU já existir em outro item do mesmo lote, os dois são
     * mesclados (estoque somado) em vez de violar o índice único `(batchId, sku)`.
     * Retorna o id do item que permanece.
     */
    suspend fun updateItemMergingDuplicates(item: ScannedCardItem): String {
        updateItem(item)
        return item.id
    }

    /** Nome do lote (vira o nome da pasta das fotos organizadas). */
    suspend fun batchName(batchId: String): String? = null

    /** Troca só a foto do item (foto movida para a pasta do lote), sem mexer no resto. */
    suspend fun updateItemPhoto(itemId: String, photoUri: String) = Unit
}

class UpsertScannedCardUseCase @Inject constructor(
    private val repository: InventoryRepository,
) {
    suspend fun execute(item: ScannedCardItem): String {
        return repository.upsertScannedCardAndRefreshBatch(item)
    }

    suspend fun saveCandidates(batchId: String, sku: String, candidateIds: List<String>) {
        repository.saveRecognitionCandidates(batchId, sku, candidateIds)
    }

    suspend fun learnPrintedTotal(tcgdexId: String, language: String, printedTotal: Int, replace: Boolean = false): Boolean =
        repository.learnPrintedTotal(tcgdexId, language, printedTotal, replace)

    suspend fun learnRarity(tcgdexId: String, language: String, rarity: String): Boolean =
        repository.learnRarity(tcgdexId, language, rarity)

    suspend fun findCatalogCard(tcgdexId: String, language: String): ReviewCandidateOption? =
        repository.findCatalogCard(tcgdexId, language)
}
