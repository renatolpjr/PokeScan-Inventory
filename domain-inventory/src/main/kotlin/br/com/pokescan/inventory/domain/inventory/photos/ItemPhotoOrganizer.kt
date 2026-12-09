package br.com.pokescan.inventory.domain.inventory.photos

import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Onde a foto vai parar: `PokeScan/<folderName>/<baseName>[_N].<ext>`. */
data class PhotoPlacement(
    val sourceUri: String,
    val folderName: String,
    val baseName: String,
)

/** Armazenamento das fotos organizadas (Android: MediaStore em Imagens/PokeScan). */
interface BatchPhotoStore {
    /**
     * Leva a foto para a pasta do lote com o nome do SKU. Fotos do próprio app (câmera ou já
     * organizadas) são movidas/renomeadas; as importadas (galeria, pasta) são copiadas e o original
     * fica onde estava. Devolve a URI final (pode ser a mesma, se já estava certa) ou null se não
     * conseguiu — nesse caso a foto continua acessível pela URI antiga.
     */
    suspend fun place(placement: PhotoPlacement): String?

    /**
     * Apaga as fotos que o app criou na pasta PokeScan e que nenhum item referencia mais (cópias
     * que sobraram de uma organização repetida). Nunca apaga foto de outro app. Devolve quantas.
     */
    suspend fun deleteUnreferenced(referencedUris: Set<String>): Int = 0
}

/** Opção em Ajustes "Organizar fotos na pasta do lote" (padrão: ligada). */
fun interface PhotoOrganizationPreference {
    suspend fun isEnabled(): Boolean
}

/** Organiza as fotos das cartas reconhecidas na pasta do lote, com o SKU no nome do arquivo. */
interface ItemPhotoOrganizer {
    /** Organiza a foto do item, se ele já estiver identificado (aprovado ou confirmado). */
    suspend fun organizeItem(itemId: String)

    /**
     * Depois de gravar [item]: se ele continua existindo ([remainingId] = id dele), organiza a foto
     * dele; se foi somado a outro item com o mesmo SKU, a foto dele (que nenhum item referencia
     * mais) vai para a pasta como `SKU_2.jpg`, `SKU_3.jpg`...
     */
    suspend fun organizeAfterSave(item: ScannedCardItem, remainingId: String)

    /** Organiza as fotos de todos os itens identificados (itens antigos e ao ligar a opção). */
    suspend fun organizeAll(): Int

    companion object {
        /** Não faz nada (testes e construções manuais dos casos de uso). */
        val NONE: ItemPhotoOrganizer = object : ItemPhotoOrganizer {
            override suspend fun organizeItem(itemId: String) = Unit
            override suspend fun organizeAfterSave(item: ScannedCardItem, remainingId: String) = Unit
            override suspend fun organizeAll(): Int = 0
        }
    }
}

/**
 * Nunca lança (só cancelamento): uma foto que não pôde ser movida não pode impedir o
 * reconhecimento nem a edição da carta; o problema vai para Ajustes → Registros.
 */
@Singleton
class DefaultItemPhotoOrganizer @Inject constructor(
    private val repository: InventoryRepository,
    private val store: BatchPhotoStore,
    private val preference: PhotoOrganizationPreference,
    private val logger: AppLogger,
) : ItemPhotoOrganizer {

    /** Worker e telas podem organizar ao mesmo tempo: um de cada vez evita nomes repetidos. */
    private val mutex = Mutex()

    override suspend fun organizeItem(itemId: String) {
        guarded("item $itemId") {
            if (!preference.isEnabled()) return@guarded
            val item = repository.getItemById(itemId) ?: return@guarded
            organizeLocked(item)
        }
    }

    override suspend fun organizeAfterSave(item: ScannedCardItem, remainingId: String) {
        if (remainingId == item.id) {
            organizeItem(item.id)
            return
        }
        guarded("foto somada ao item $remainingId") {
            if (!preference.isEnabled() || !isEligible(item)) return@guarded
            place(item)
        }
    }

    override suspend fun organizeAll(): Int {
        if (!preference.isEnabled()) return 0
        var moved = 0
        val items = runCatching { repository.listItemsSnapshot() }.getOrElse { error ->
            if (error is CancellationException) throw error
            return 0
        }
        // Primeiro apaga as cópias repetidas: libera "SKU.jpg" para a foto que ficou com "SKU_2.jpg".
        removeOrphans()
        // Cada item é relido já com o mutex: duas organizações seguidas (abertura + botão) não podem
        // agir sobre o mesmo retrato antigo, senão a foto é copiada de novo (SKU_2.jpg).
        items.filter(::isEligible).forEach { snapshot ->
            guarded("item ${snapshot.id}") {
                val fresh = repository.getItemById(snapshot.id) ?: return@guarded
                if (organizeLocked(fresh)) moved++
            }
        }

        if (moved > 0) {
            logger.log(LogLevel.INFO, LogType.SISTEMA, "Fotos organizadas", "$moved fotos levadas para a pasta do lote com o SKU no nome")
        }
        return moved
    }

    /** Cópias de uma organização repetida: na pasta do app, mas fora de qualquer item. */
    private suspend fun removeOrphans() {
        guarded("cópias sem item") {
            val referenced = repository.listItemsSnapshot().mapNotNullTo(HashSet()) { it.localPhotoUri }
            val removed = store.deleteUnreferenced(referenced)
            if (removed > 0) {
                logger.log(LogLevel.INFO, LogType.SISTEMA, "Cópias duplicadas removidas", "$removed fotos repetidas apagadas da pasta PokeScan")
            }
        }
    }

    /** true se a URI da foto mudou (foto movida/copiada para a pasta do lote). */
    private suspend fun organizeLocked(item: ScannedCardItem): Boolean {
        if (!isEligible(item)) return false
        val newUri = place(item) ?: return false
        if (newUri == item.localPhotoUri) return false
        repository.updateItemPhoto(item.id, newUri)
        return true
    }

    private suspend fun place(item: ScannedCardItem): String? {
        val source = item.localPhotoUri ?: return null
        val placement = PhotoPlacement(
            sourceUri = source,
            folderName = PhotoNaming.folderName(repository.batchName(item.batchId), item.batchId),
            baseName = PhotoNaming.baseName(item.sku),
        )
        val result = store.place(placement)
        if (result == null) {
            logger.log(
                LogLevel.AVISO, LogType.SISTEMA, "Foto não organizada",
                "Não foi possível levar a foto de ${item.name} (${item.sku}) para a pasta do lote",
                detail = "Origem: $source\nDestino: ${PhotoNaming.ROOT_FOLDER}/${placement.folderName}/${placement.baseName}",
                tcgdexId = item.tcgdexId,
            )
        }
        return result
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            mutex.withLock { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching {
                logger.log(LogLevel.AVISO, LogType.SISTEMA, "Foto não organizada", "Falha ao organizar a foto ($what): ${e.javaClass.simpleName}")
            }
        }
    }

    companion object {
        /** Só cartas com SKU definitivo: aprovadas automaticamente ou confirmadas. */
        fun isEligible(item: ScannedCardItem): Boolean =
            (item.reviewStatus == ReviewStatus.AUTO_APPROVED || item.reviewStatus == ReviewStatus.CONFIRMED) &&
                !item.tcgdexId.startsWith(UNIDENTIFIED_ID) &&
                !item.localPhotoUri.isNullOrBlank() &&
                item.sku.isNotBlank()
    }
}
