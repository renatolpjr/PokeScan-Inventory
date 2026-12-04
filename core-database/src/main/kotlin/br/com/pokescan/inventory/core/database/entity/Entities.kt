package br.com.pokescan.inventory.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "inventory_batches",
    indices = [Index(value = ["status", "createdAt"], name = "idx_batches_status_createdAt")],
)
data class InventoryBatchEntity(
    @PrimaryKey val id: String,
    val name: String,
    val status: String = "OPEN",
    val sourceType: String,
    val totalItems: Int = 0,
    val reviewedItems: Int = 0,
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "scanned_card_items",
    foreignKeys = [
        ForeignKey(
            entity = InventoryBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["batchId", "sku"], unique = true, name = "idx_items_batch_sku"),
        Index(value = ["sku"], name = "idx_items_sku"),
        Index(value = ["batchId", "reviewStatus"], name = "idx_items_review"),
        Index(value = ["tcgdexId"], name = "idx_items_tcgdexId"),
    ],
)
data class ScannedCardItemEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val tcgdexId: String,
    val sku: String,
    val skuManuallyEdited: Int = 0,
    val name: String,
    val expansion: String? = null,
    val cardNumber: String? = null,
    val rarity: String? = null,
    val tcgdexImageUrl: String? = null,
    val language: String = "Português",
    val languageCode: String = "pt",
    val condition: String = "NM",
    val cardVersion: String = "NORMAL",
    val stock: Int = 1,
    val price: Double? = null,
    val costPrice: Double? = null,
    val localPhotoUri: String? = null,
    val confidenceScore: Int = 0,
    val reviewStatus: String = "NEEDS_REVIEW",
    val createdAt: Long,
    val updatedAt: Long,
    /** `RecognitionDiagnosis.encode()`; coluna adicionada na versão 2 do banco. */
    val recognitionIssue: String? = null,
    /** 1 = o preço veio do MYP Cards (pode ser atualizado sozinho); 0 = digitado. Versão 4. */
    @ColumnInfo(defaultValue = "0") val priceFromMarket: Int = 0,
    /**
     * Nome impresso em ideogramas/kana (cartas japonesas e chinesas); `name` fica com o nome em
     * letras latinas. null = o nome impresso já é latino. Versão 6.
     */
    val originalName: String? = null,
)

@Entity(
    tableName = "catalog_sets",
    primaryKeys = ["id", "lang"],
    indices = [Index(value = ["lang", "printedCode"], name = "idx_sets_lang_printedCode")],
)
data class CatalogSetEntity(
    val id: String,
    val lang: String,
    val name: String,
    val serieId: String? = null,
    val serieName: String? = null,
    val printedTotal: Int? = null,
    val total: Int? = null,
    val releaseDate: String? = null,
    val symbolUrl: String? = null,
    val logoUrl: String? = null,
    val printedCode: String? = null,
    val syncedAt: Long,
)

@Entity(
    tableName = "catalog_cards",
    primaryKeys = ["id", "lang"],
    foreignKeys = [
        ForeignKey(
            entity = CatalogSetEntity::class,
            parentColumns = ["id", "lang"],
            childColumns = ["setId", "lang"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["setId", "localId"], name = "idx_cards_set_localId"),
        Index(value = ["lang", "name"], name = "idx_cards_name"),
        Index(value = ["setId", "lang"], name = "idx_cards_set_lang"),
    ],
)
data class CatalogCardEntity(
    val id: String,
    val lang: String,
    val localId: String,
    val name: String,
    val setId: String,
    val setName: String? = null,
    val imageBase: String? = null,
    val rarity: String? = null,
    val category: String? = null,
    val illustrator: String? = null,
    val hp: Int? = null,
    val types: List<String> = emptyList(),
    val syncedAt: Long,
    /** Nome em letras latinas quando `name` está em japonês/chinês (`LatinNameResolver`). Versão 6. */
    val latinName: String? = null,
)

@Entity(
    tableName = "printed_code_map",
    primaryKeys = ["printedCode", "lang"],
    indices = [
        Index(value = ["setId", "lang"], name = "idx_printed_code_set_lang"),
    ],
    foreignKeys = [
        ForeignKey(
            entity = CatalogSetEntity::class,
            parentColumns = ["id", "lang"],
            childColumns = ["setId", "lang"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PrintedCodeMapEntity(
    val printedCode: String,
    val lang: String,
    val setId: String,
    val confidence: Double = 1.0,
    val source: String = "SEED",
    val updatedAt: Long,
)

@Entity(
    tableName = "recognition_candidates",
    foreignKeys = [
        ForeignKey(
            entity = ScannedCardItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["itemId", "rank"], unique = true, name = "idx_candidates_item_rank")],
)
data class RecognitionCandidateEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val tcgdexId: String,
    val score: Double,
    val ocrScore: Double,
    val visualScore: Double? = null,
    val rank: Int,
    val source: String,
)

@Entity(
    tableName = "vision_embeddings",
    primaryKeys = ["tcgdexId", "modelVersion"],
)
data class VisionEmbeddingEntity(
    val tcgdexId: String,
    val modelVersion: String,
    val dim: Int,
    val vector: ByteArray,
    val createdAt: Long,
)

@Entity(
    tableName = "scan_queue_entries",
    foreignKeys = [
        ForeignKey(
            entity = InventoryBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["batchId", "status", "orderIndex"], name = "idx_queue_batch_status")],
)
data class ScanQueueEntryEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val uri: String,
    val orderIndex: Int,
    val status: String = "PENDING",
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Coleção + quantas cartas dela já estão no catálogo local (resultado de consulta, não tabela). */
data class CatalogSetWithCardCount(
    @Embedded val set: CatalogSetEntity,
    val syncedCards: Int,
)

/**
 * O que o app aprendeu sobre uma coleção da TCGdex no MYP Cards: a sigla da edição lá e o
 * formato do código das cartas (`pokemon_cri_041/086`, `pokemon_tr_028/82`...).
 * `source` = SEED (validado e embarcado no app) ou LEARNED (aprendido nas consultas).
 */
@Entity(tableName = "myp_set_formats")
data class MypSetFormatEntity(
    @PrimaryKey val setId: String,
    val editionCode: String? = null,
    val codePrefix: String? = null,
    /** Largura do número com zeros à esquerda; null = desconhecida. */
    val numberWidth: Int? = null,
    /** Ex.: "/086"; "" = código sem total; null = desconhecido. */
    val totalSuffix: String? = null,
    /** O número tem letras minúsculas no MYP (`tg11`, `swsh103`). */
    val lowercaseLetters: Boolean = false,
    val successes: Int = 0,
    val failures: Int = 0,
    val source: String = "LEARNED",
    val updatedAt: Long,
)

/**
 * Preço de mercado de uma carta (por idioma), em BRL, vindo do MYP Cards.
 * `status`: FOUND, NOT_FOUND (carta não achada no MYP) ou ERROR (falha temporária).
 */
@Entity(
    tableName = "market_prices",
    primaryKeys = ["tcgdexId", "languageCode"],
)
data class MarketPriceEntity(
    val tcgdexId: String,
    val languageCode: String,
    val status: String,
    val minPrice: Double? = null,
    val avgPrice: Double? = null,
    val maxPrice: Double? = null,
    val currency: String = "BRL",
    val mypProductId: Long? = null,
    val mypCardCode: String? = null,
    val productUrl: String? = null,
    /** Como foi encontrada (id, formato aprendido, busca por nome...) ou as tentativas feitas. */
    val detail: String? = null,
    val fetchedAt: Long,
)

/**
 * Registro de eventos do app (preços, reconhecimento, catálogo, exportação) para a tela
 * Ajustes → Registros. `level`: INFO, AVISO ou ERRO.
 */
@Entity(
    tableName = "app_logs",
    indices = [
        Index(value = ["timestamp"], name = "idx_logs_timestamp"),
        Index(value = ["type", "timestamp"], name = "idx_logs_type_timestamp"),
    ],
)
data class AppLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val level: String,
    val type: String,
    val title: String,
    val message: String,
    val detail: String? = null,
    val tcgdexId: String? = null,
)

/**
 * Cache dos dados de carta obtidos pelo fluxo resiliente (TCGdex com timeout curto ou PokéWallet).
 * `origin`: TCGDEX ou POKEWALLET. `externalId`: id da carta na PokéWallet (mapeamento
 * tcgdexId ↔ PokéWallet, para não buscar de novo). `types`/`attacks`: listas pelo conversor.
 */
@Entity(tableName = "card_data_cache", primaryKeys = ["tcgdexId", "languageCode"])
data class CardDataCacheEntity(
    val tcgdexId: String,
    val languageCode: String,
    val origin: String,
    val name: String,
    val setName: String? = null,
    val setCode: String? = null,
    val number: String? = null,
    val printedTotal: Int? = null,
    val rarity: String? = null,
    val imageUrl: String? = null,
    val hp: Int? = null,
    val types: List<String> = emptyList(),
    val attacks: List<String> = emptyList(),
    val externalId: String? = null,
    val fetchedAt: Long,
)

/** Limitador e circuit breaker de uma API externa (`api` = "pokewallet"). */
@Entity(tableName = "api_quota_state")
data class ApiQuotaStateEntity(
    @PrimaryKey val api: String,
    val hourWindowStart: Long,
    val hourCount: Int,
    val dayWindowStart: Long,
    val dayCount: Int,
    val consecutiveFailures: Int,
    val openUntil: Long,
    val reportedRemainingHour: Int? = null,
    val reportedRemainingDay: Int? = null,
)
