package br.com.pokescan.inventory.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import br.com.pokescan.inventory.core.database.entity.ApiQuotaStateEntity
import br.com.pokescan.inventory.core.database.entity.AppLogEntity
import br.com.pokescan.inventory.core.database.entity.CardDataCacheEntity
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetWithCardCount
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import br.com.pokescan.inventory.core.database.entity.MarketPriceEntity
import br.com.pokescan.inventory.core.database.entity.MypSetFormatEntity
import br.com.pokescan.inventory.core.database.entity.PrintedCodeMapEntity
import br.com.pokescan.inventory.core.database.entity.RecognitionCandidateEntity
import br.com.pokescan.inventory.core.database.entity.ScanQueueEntryEntity
import br.com.pokescan.inventory.core.database.entity.ScannedCardItemEntity
import br.com.pokescan.inventory.core.database.entity.VisionEmbeddingEntity
import kotlinx.coroutines.flow.Flow

data class BatchWithCount(
    val id: String,
    val name: String,
    val status: String,
    val totalItems: Int,
    val reviewedItems: Int,
    val createdAt: Long,
    val itemCount: Int,
)

/** Id e numeração de um item (correção do total impresso da coleção). */
data class ItemCardNumber(
    val id: String,
    val cardNumber: String,
)

data class QueueStatsRow(
    val total: Int,
    val pending: Int,
    val processing: Int,
    val done: Int,
    val failed: Int,
    val skipped: Int,
)

@Dao
interface BatchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(batch: InventoryBatchEntity)

    @Query("SELECT * FROM inventory_batches WHERE id = :batchId LIMIT 1")
    suspend fun getById(batchId: String): InventoryBatchEntity?

    @Query(
        """
        SELECT b.id, b.name, b.status, b.totalItems, b.reviewedItems, b.createdAt,
               COALESCE(SUM(i.stock), 0) AS itemCount
        FROM inventory_batches b
        LEFT JOIN scanned_card_items i ON i.batchId = b.id
        GROUP BY b.id
        ORDER BY b.createdAt DESC
        """,
    )
    fun observeBatchesWithCount(): Flow<List<BatchWithCount>>

    @Query("UPDATE inventory_batches SET totalItems = :totalItems, updatedAt = strftime('%s','now')*1000 WHERE id = :batchId")
    suspend fun updateTotalItems(batchId: String, totalItems: Int)

    @Query("UPDATE inventory_batches SET reviewedItems = :reviewedItems, updatedAt = strftime('%s','now')*1000 WHERE id = :batchId")
    suspend fun updateReviewedItems(batchId: String, reviewedItems: Int)

    @Query("DELETE FROM inventory_batches WHERE id = :batchId")
    suspend fun deleteById(batchId: String)
}

@Dao
interface ScannedCardItemDao {
    @Query(
        """
        INSERT INTO scanned_card_items (
            id, batchId, tcgdexId, sku, skuManuallyEdited, name, expansion, cardNumber, rarity,
            tcgdexImageUrl, language, languageCode, condition, cardVersion, stock, price, costPrice,
            localPhotoUri, confidenceScore, reviewStatus, createdAt, updatedAt, recognitionIssue, originalName
        ) VALUES (
            :id, :batchId, :tcgdexId, :sku, :skuManuallyEdited, :name, :expansion, :cardNumber, :rarity,
            :tcgdexImageUrl, :language, :languageCode, :condition, :cardVersion, :stock, :price, :costPrice,
            :localPhotoUri, :confidenceScore, :reviewStatus, :createdAt, :updatedAt, :recognitionIssue, :originalName
        )
        """,
    )
    suspend fun insertItem(
        id: String,
        batchId: String,
        tcgdexId: String,
        sku: String,
        skuManuallyEdited: Int,
        name: String,
        expansion: String?,
        cardNumber: String?,
        rarity: String?,
        tcgdexImageUrl: String?,
        language: String,
        languageCode: String,
        condition: String,
        cardVersion: String,
        stock: Int,
        price: Double?,
        costPrice: Double?,
        localPhotoUri: String?,
        confidenceScore: Int,
        reviewStatus: String,
        createdAt: Long,
        updatedAt: Long,
        recognitionIssue: String?,
        originalName: String? = null,
    )

    @Query("UPDATE scanned_card_items SET stock = stock + :delta, updatedAt = :updatedAt WHERE id = :id")
    suspend fun incrementStock(id: String, delta: Int, updatedAt: Long)

    @Query("SELECT id FROM scanned_card_items WHERE batchId = :batchId AND sku = :sku LIMIT 1")
    suspend fun getIdByBatchAndSku(batchId: String, sku: String): String?

    /** Numeração completa ("246/208") já gravada em algum item desta carta. */
    @Query("SELECT cardNumber FROM scanned_card_items WHERE tcgdexId = :tcgdexId AND cardNumber LIKE '%/%' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findFullCardNumber(tcgdexId: String): String?

    /** Itens com numeração completa de qualquer carta da coleção (para corrigir o total). */
    @Query(
        """
        SELECT id, cardNumber FROM scanned_card_items
        WHERE tcgdexId IN (SELECT id FROM catalog_cards WHERE setId = :setId) AND cardNumber LIKE '%/%'
        """,
    )
    suspend fun findFullNumbersInSet(setId: String): List<ItemCardNumber>

    @Query("UPDATE scanned_card_items SET cardNumber = :cardNumber, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCardNumber(id: String, cardNumber: String, updatedAt: Long)

    @Query("SELECT * FROM scanned_card_items ORDER BY createdAt DESC")
    fun observeAllItems(): Flow<List<ScannedCardItemEntity>>

    @Query("SELECT * FROM scanned_card_items WHERE reviewStatus IN ('NEEDS_REVIEW', 'UNIDENTIFIED') ORDER BY createdAt DESC")
    fun observePendingReviewItems(): Flow<List<ScannedCardItemEntity>>

    @Query("SELECT * FROM scanned_card_items WHERE id = :itemId LIMIT 1")
    suspend fun getById(itemId: String): ScannedCardItemEntity?

    @Query("SELECT COUNT(*) FROM scanned_card_items WHERE batchId = :batchId AND sku = :sku")
    suspend fun countByBatchAndSku(batchId: String, sku: String): Int

    @Query("SELECT COALESCE(SUM(stock), 0) FROM scanned_card_items WHERE batchId = :batchId")
    suspend fun sumStockByBatch(batchId: String): Int

    @Query("SELECT COUNT(*) FROM scanned_card_items WHERE batchId = :batchId AND reviewStatus = 'CONFIRMED'")
    suspend fun countConfirmedByBatch(batchId: String): Int

    @Query(
        """
        UPDATE scanned_card_items
        SET tcgdexId = :tcgdexId,
            sku = :sku,
            skuManuallyEdited = :skuManuallyEdited,
            name = :name,
            expansion = :expansion,
            cardNumber = :cardNumber,
            rarity = :rarity,
            tcgdexImageUrl = :tcgdexImageUrl,
            language = :language,
            languageCode = :languageCode,
            condition = :condition,
            cardVersion = :cardVersion,
            stock = :stock,
            price = :price,
            costPrice = :costPrice,
            localPhotoUri = :localPhotoUri,
            confidenceScore = :confidenceScore,
            reviewStatus = :reviewStatus,
            recognitionIssue = :recognitionIssue,
            priceFromMarket = :priceFromMarket,
            originalName = :originalName,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateById(
        id: String,
        tcgdexId: String,
        sku: String,
        skuManuallyEdited: Int,
        name: String,
        expansion: String?,
        cardNumber: String?,
        rarity: String?,
        tcgdexImageUrl: String?,
        language: String,
        languageCode: String,
        condition: String,
        cardVersion: String,
        stock: Int,
        price: Double?,
        costPrice: Double?,
        localPhotoUri: String?,
        confidenceScore: Int,
        reviewStatus: String,
        updatedAt: Long,
        recognitionIssue: String?,
        priceFromMarket: Int,
        originalName: String?,
    )

    /**
     * Preço de venda vindo do MYP para todos os itens da carta+idioma, sem tocar nos preços
     * digitados (priceFromMarket = 0 com preço preenchido).
     */
    @Query(
        """
        UPDATE scanned_card_items SET price = :price, priceFromMarket = 1, updatedAt = :updatedAt
        WHERE tcgdexId = :tcgdexId AND languageCode = :languageCode
          AND (price IS NULL OR priceFromMarket = 1)
        """,
    )
    suspend fun applyMarketPrice(tcgdexId: String, languageCode: String, price: Double, updatedAt: Long): Int

    /** Botão "Atualizar preço" do detalhe: sobrescreve o preço deste item. */
    @Query("UPDATE scanned_card_items SET price = :price, priceFromMarket = 1, updatedAt = :updatedAt WHERE id = :itemId")
    suspend fun forceMarketPrice(itemId: String, price: Double, updatedAt: Long)

    @Query("UPDATE scanned_card_items SET rarity = :rarity WHERE tcgdexId = :tcgdexId AND (rarity IS NULL OR rarity = '')")
    suspend fun fillRarity(tcgdexId: String, rarity: String): Int

    @Query("SELECT COUNT(*) FROM scanned_card_items WHERE tcgdexId = :tcgdexId AND (rarity IS NULL OR rarity = '')")
    suspend fun countWithoutRarity(tcgdexId: String): Int

    @Query("UPDATE scanned_card_items SET reviewStatus = 'CONFIRMED', recognitionIssue = NULL, updatedAt = :updatedAt WHERE id = :itemId")
    suspend fun markAsConfirmed(itemId: String, updatedAt: Long)

    @Query("DELETE FROM scanned_card_items WHERE id = :itemId")
    suspend fun deleteById(itemId: String)

    /** Foto movida para a pasta do lote (Imagens/PokeScan/<lote>/<SKU>.jpg). */
    @Query("UPDATE scanned_card_items SET localPhotoUri = :photoUri WHERE id = :itemId")
    suspend fun updatePhotoUri(itemId: String, photoUri: String)

    @Query("SELECT * FROM scanned_card_items WHERE batchId = :batchId")
    suspend fun getByBatch(batchId: String): List<ScannedCardItemEntity>

    @Query("SELECT * FROM scanned_card_items")
    suspend fun listAll(): List<ScannedCardItemEntity>

    /** Backfill do nome latino (v6): só os dois campos de nome. */
    @Query("UPDATE scanned_card_items SET name = :name, originalName = :originalName WHERE id = :id")
    suspend fun updateNames(id: String, name: String, originalName: String?)

    /** Backfill da coleção em letras latinas (sem migração: mesma coluna). */
    @Query("UPDATE scanned_card_items SET expansion = :expansion WHERE id = :id")
    suspend fun updateExpansion(id: String, expansion: String?)
}

@Dao
interface CatalogDao {
    @Upsert
    suspend fun upsertSets(sets: List<CatalogSetEntity>)

    /** Registra coleções recém-listadas sem sobrescrever as que já têm detalhe (sigla, data...). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSetsIfAbsent(sets: List<CatalogSetEntity>)

    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM catalog_cards c WHERE c.setId = s.id AND c.lang = s.lang) AS syncedCards
        FROM catalog_sets s
        WHERE s.lang = :lang
        ORDER BY s.releaseDate DESC, s.name
        """,
    )
    fun observeSetsWithCardCount(lang: String): Flow<List<CatalogSetWithCardCount>>

    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM catalog_cards c WHERE c.setId = s.id AND c.lang = s.lang) AS syncedCards
        FROM catalog_sets s
        WHERE s.id = :setId AND s.lang = :lang
        LIMIT 1
        """,
    )
    fun observeSetWithCardCount(setId: String, lang: String): Flow<CatalogSetWithCardCount?>

    /** Ordena "2" antes de "10" e mantém códigos como "TG05" juntos. */
    @Query("SELECT * FROM catalog_cards WHERE setId = :setId AND lang = :lang ORDER BY LENGTH(localId), localId")
    fun observeCardsBySet(setId: String, lang: String): Flow<List<CatalogCardEntity>>

    @Query("SELECT COUNT(*) FROM catalog_cards")
    suspend fun countCards(): Int

    /** Cartas sincronizadas no idioma (0 = catálogo do idioma ausente no aparelho). */
    @Query("SELECT COUNT(*) FROM catalog_cards WHERE lang = :lang")
    suspend fun countCardsByLang(lang: String): Int

    @Upsert
    suspend fun upsertCards(cards: List<CatalogCardEntity>)

    @Query(
        "SELECT * FROM catalog_cards WHERE lang = :lang AND (name LIKE '%' || :name || '%' " +
            "OR latinName LIKE '%' || :name || '%') ORDER BY COALESCE(latinName, name)",
    )
    fun searchCardsByName(lang: String, name: String): Flow<List<CatalogCardEntity>>

    @Query("SELECT * FROM catalog_cards WHERE setId = :setId AND lang = :lang")
    suspend fun findCardsBySet(setId: String, lang: String): List<CatalogCardEntity>

    @Query("SELECT printedTotal FROM catalog_sets WHERE id = :setId AND lang = :lang LIMIT 1")
    suspend fun findSetPrintedTotal(setId: String, lang: String): Int?

    @Query(
        """
        SELECT * FROM catalog_cards
        WHERE lang = :lang AND name LIKE '%' || :name || '%' AND localId IN (:localIds)
        LIMIT 12
        """,
    )
    suspend fun findCardsByNameAndLocalIds(lang: String, name: String, localIds: List<String>): List<CatalogCardEntity>

    /**
     * Cartas de um idioma com um destes números (todas as coleções). O nome é comparado no código
     * (`CardNameMatch`): o LIKE do SQLite não entende ゛/゜ trocados pelo OCR (パ × バ).
     */
    @Query("SELECT * FROM catalog_cards WHERE lang = :lang AND localId IN (:localIds)")
    suspend fun findCardsByLocalIds(lang: String, localIds: List<String>): List<CatalogCardEntity>

    /** "065/103" sem sigla: cartas com esse número em coleções de 103 cartas impressas. */
    @Query(
        """
        SELECT c.* FROM catalog_cards c
        JOIN catalog_sets s ON s.id = c.setId AND s.lang = c.lang
        WHERE c.lang = :lang AND c.localId IN (:localIds) AND s.printedTotal = :printedTotal
        LIMIT 12
        """,
    )
    suspend fun findCardsByLocalIdsAndPrintedTotal(localIds: List<String>, printedTotal: Int, lang: String): List<CatalogCardEntity>

    /** Sigla oficial impressa (ex.: SVI) gravada pela sincronização do catálogo. */
    /** A mesma carta em todos os idiomas sincronizados (o id da TCGdex é igual entre idiomas). */
    @Query("SELECT * FROM catalog_cards WHERE id = :cardId")
    suspend fun findCardInAllLanguages(cardId: String): List<CatalogCardEntity>

    @Query("SELECT * FROM catalog_sets WHERE id = :setId")
    suspend fun findSetInAllLanguages(setId: String): List<CatalogSetEntity>

    @Query("UPDATE catalog_cards SET rarity = :rarity WHERE id = :cardId AND lang = :lang")
    suspend fun updateRarity(cardId: String, lang: String, rarity: String)

    @Query("SELECT id FROM catalog_sets WHERE printedCode = :printedCode LIMIT 1")
    suspend fun findSetIdByPrintedCode(printedCode: String): String?

    /** Total impresso aprendido pelo rodapé (coleções da PokéWallet vêm sem ele). Só grava se vazio. */
    @Query("UPDATE catalog_sets SET printedTotal = :printedTotal WHERE id = :setId AND lang = :lang AND printedTotal IS NULL")
    suspend fun fillPrintedTotal(setId: String, lang: String, printedTotal: Int): Int

    /** Correção manual do total aprendido (o usuário digitou a numeração certa no detalhe). */
    @Query("UPDATE catalog_sets SET printedTotal = :printedTotal WHERE id = :setId AND lang = :lang")
    suspend fun replacePrintedTotal(setId: String, lang: String, printedTotal: Int): Int

    /** Raridade lida no rodapé; só grava se a carta ainda não tem. */
    @Query("UPDATE catalog_cards SET rarity = :rarity WHERE id = :cardId AND lang = :lang AND (rarity IS NULL OR rarity = '')")
    suspend fun fillRarity(cardId: String, lang: String, rarity: String): Int

    /**
     * Campo "Coleção" da edição manual: nome, sigla (com ou sem ponto) ou id contendo o texto.
     * Sigla/nome exatos primeiro, depois as coleções mais novas.
     */
    @Query(
        """
        SELECT * FROM catalog_sets
        WHERE lang = :lang AND (
            name LIKE '%' || :query || '%'
            OR UPPER(COALESCE(printedCode, '')) LIKE '%' || UPPER(:query) || '%'
            OR REPLACE(UPPER(COALESCE(printedCode, '')), '.', '') LIKE '%' || REPLACE(UPPER(:query), '.', '') || '%'
            OR UPPER(id) LIKE UPPER(:query) || '%'
        )
        ORDER BY
            CASE WHEN UPPER(COALESCE(printedCode, '')) = UPPER(:query) OR UPPER(name) = UPPER(:query) THEN 0 ELSE 1 END,
            releaseDate DESC, name
        LIMIT :limit
        """,
    )
    suspend fun searchSets(lang: String, query: String, limit: Int): List<CatalogSetEntity>

    /** Sigla sem pontos/espaços ("CSV95C" acha "CSV9.5C"): o OCR costuma perder o ponto. */
    @Query("SELECT id FROM catalog_sets WHERE REPLACE(REPLACE(UPPER(printedCode), '.', ''), ' ', '') = :looseCode LIMIT 1")
    suspend fun findSetIdByLoosePrintedCode(looseCode: String): String?

    /** Coleções japonesas/chinesas da TCGdex: o id é a própria sigla impressa (SV6, S12a, M2a). */
    @Query("SELECT id FROM catalog_sets WHERE lang = :lang AND UPPER(id) = UPPER(:code) LIMIT 1")
    suspend fun findSetIdIgnoringCase(lang: String, code: String): String?

    /** Coleções do idioma que têm alguma carta com um destes números (para casar sigla lida torta). */
    @Query(
        """
        SELECT DISTINCT s.* FROM catalog_sets s
        JOIN catalog_cards c ON c.setId = s.id AND c.lang = s.lang
        WHERE s.lang = :lang AND c.localId IN (:localIds)
        """,
    )
    suspend fun findSetsWithLocalIds(lang: String, localIds: List<String>): List<CatalogSetEntity>

    /** Cartas da PokéWallet (id `pw-...`) de um idioma com um destes números, com o total da coleção. */
    @Query(
        """
        SELECT c.* FROM catalog_cards c
        JOIN catalog_sets s ON s.id = c.setId AND s.lang = c.lang
        WHERE c.lang = :lang AND c.id LIKE 'pw-%' AND c.localId IN (:localIds)
        ORDER BY s.releaseDate DESC
        """,
    )
    suspend fun findPokeWalletCardsByLocalIds(lang: String, localIds: List<String>): List<CatalogCardEntity>

    @Query("SELECT * FROM catalog_cards WHERE id IN (:ids) AND lang = :lang")
    suspend fun findCardsByIds(ids: List<String>, lang: String): List<CatalogCardEntity>

    /** Cartas em japonês/chinês ainda sem nome latino (backfill da v6 e catálogos antigos). */
    @Query("SELECT * FROM catalog_cards WHERE lang IN (:langs) AND latinName IS NULL LIMIT :limit")
    suspend fun findCardsWithoutLatinName(langs: List<String>, limit: Int): List<CatalogCardEntity>

    @Query("UPDATE catalog_cards SET latinName = :latinName WHERE id = :cardId AND lang = :lang")
    suspend fun updateLatinName(cardId: String, lang: String, latinName: String)

    /** Sigla vinda do mapa fixo de siglas impressas (quando a sincronização não trouxe). */
    @Query("SELECT printedCode FROM printed_code_map WHERE setId = :setId ORDER BY confidence DESC LIMIT 1")
    suspend fun findPrintedCodeFromMap(setId: String): String?
}

@Dao
interface PrintedCodeMapDao {
    @Upsert
    suspend fun upsert(items: List<PrintedCodeMapEntity>)

    @Query("SELECT setId FROM printed_code_map WHERE printedCode = :printedCode AND lang = :lang LIMIT 1")
    suspend fun resolveSetId(printedCode: String, lang: String): String?
}

@Dao
interface RecognitionCandidateDao {
    @Upsert
    suspend fun upsert(candidates: List<RecognitionCandidateEntity>)

    @Query("DELETE FROM recognition_candidates WHERE itemId = :itemId")
    suspend fun deleteByItemId(itemId: String)

    @Query("SELECT * FROM recognition_candidates WHERE itemId = :itemId ORDER BY rank ASC")
    suspend fun findByItemId(itemId: String): List<RecognitionCandidateEntity>
}

@Dao
interface VisionEmbeddingDao {
    @Upsert
    suspend fun upsert(embedding: VisionEmbeddingEntity)

    @Query("SELECT * FROM vision_embeddings WHERE tcgdexId = :tcgdexId AND modelVersion = :modelVersion LIMIT 1")
    suspend fun find(tcgdexId: String, modelVersion: String): VisionEmbeddingEntity?
}

@Dao
interface ScanQueueDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entries: List<ScanQueueEntryEntity>)

    @Query("SELECT * FROM scan_queue_entries WHERE batchId = :batchId ORDER BY orderIndex")
    suspend fun listByBatch(batchId: String): List<ScanQueueEntryEntity>

    @Query("SELECT * FROM scan_queue_entries WHERE batchId = :batchId AND status IN (:status1, :status2) ORDER BY orderIndex")
    suspend fun listByTwoStatuses(batchId: String, status1: String, status2: String): List<ScanQueueEntryEntity>

    @Query("SELECT COALESCE(MAX(orderIndex), -1) + 1 FROM scan_queue_entries WHERE batchId = :batchId")
    suspend fun getNextOrderIndex(batchId: String): Int

    @Query(
        """
        UPDATE scan_queue_entries
        SET status = :status,
            attempts = :attempts,
            lastError = :lastError,
            updatedAt = :updatedAt
        WHERE id = :entryId
        """,
    )
    suspend fun updateStatus(
        entryId: String,
        status: String,
        attempts: Int,
        lastError: String?,
        updatedAt: Long,
    )

    @Query(
        """
        SELECT
          COUNT(*) AS total,
          SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END) AS pending,
          SUM(CASE WHEN status = 'PROCESSING' THEN 1 ELSE 0 END) AS processing,
          SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done,
          SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
          SUM(CASE WHEN status = 'SKIPPED' THEN 1 ELSE 0 END) AS skipped
        FROM scan_queue_entries
        WHERE batchId = :batchId
        """,
    )
    fun observeStats(batchId: String): Flow<QueueStatsRow>
}

/**
 * Insere o item ou, se já existir um com o mesmo `(batchId, sku)`, soma o estoque.
 *
 * Não usa `INSERT ... ON CONFLICT DO UPDATE` (UPSERT), que exige SQLite 3.24+:
 * Android 8–10 (API 26–29, dentro do minSdk) trazem SQLite 3.18–3.22.
 * Chame dentro de uma transação (`withTransaction`) para ser atômico.
 */
suspend fun ScannedCardItemDao.upsertSummingStock(
    id: String,
    batchId: String,
    tcgdexId: String,
    sku: String,
    skuManuallyEdited: Int,
    name: String,
    expansion: String?,
    cardNumber: String?,
    rarity: String?,
    tcgdexImageUrl: String?,
    language: String,
    languageCode: String,
    condition: String,
    cardVersion: String,
    stock: Int,
    price: Double?,
    costPrice: Double?,
    localPhotoUri: String?,
    confidenceScore: Int,
    reviewStatus: String,
    createdAt: Long,
    updatedAt: Long,
    recognitionIssue: String? = null,
    originalName: String? = null,
) {
    val existingId = getIdByBatchAndSku(batchId, sku)
    if (existingId != null) {
        incrementStock(existingId, stock, updatedAt)
        return
    }
    insertItem(
        id = id, batchId = batchId, tcgdexId = tcgdexId, sku = sku, skuManuallyEdited = skuManuallyEdited,
        name = name, expansion = expansion, cardNumber = cardNumber, rarity = rarity,
        tcgdexImageUrl = tcgdexImageUrl, language = language, languageCode = languageCode,
        condition = condition, cardVersion = cardVersion, stock = stock, price = price, costPrice = costPrice,
        localPhotoUri = localPhotoUri, confidenceScore = confidenceScore, reviewStatus = reviewStatus,
        createdAt = createdAt, updatedAt = updatedAt, recognitionIssue = recognitionIssue,
        originalName = originalName,
    )
}

@Dao
interface MarketPriceDao {
    @Query("SELECT * FROM myp_set_formats WHERE setId = :setId LIMIT 1")
    suspend fun getSetFormat(setId: String): MypSetFormatEntity?

    @Upsert
    suspend fun upsertSetFormat(entity: MypSetFormatEntity)

    /** Sementes não sobrescrevem o que já foi aprendido no aparelho. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSetFormatsIfAbsent(entities: List<MypSetFormatEntity>)

    @Query("SELECT * FROM market_prices WHERE tcgdexId = :tcgdexId AND languageCode = :languageCode LIMIT 1")
    suspend fun getPrice(tcgdexId: String, languageCode: String): MarketPriceEntity?

    @Query("SELECT mypProductId FROM market_prices WHERE tcgdexId = :tcgdexId AND mypProductId IS NOT NULL LIMIT 1")
    suspend fun getKnownProductId(tcgdexId: String): Long?

    /** Esquece o produto/link do MYP da carta (a numeração mudou: o código precisa ser refeito). */
    @Query("DELETE FROM market_prices WHERE tcgdexId = :tcgdexId")
    suspend fun deletePrices(tcgdexId: String): Int

    @Upsert
    suspend fun upsertPrice(entity: MarketPriceEntity)

    @Query("SELECT * FROM market_prices")
    fun observeAllPrices(): Flow<List<MarketPriceEntity>>

    @Query("SELECT * FROM market_prices WHERE tcgdexId = :tcgdexId AND languageCode = :languageCode LIMIT 1")
    fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPriceEntity?>
}

@Dao
interface AppLogDao {
    @Insert
    suspend fun insert(entry: AppLogEntity): Long

    /** Filtros opcionais (null = todos). [query] procura em título, mensagem, detalhe e id. */
    @Query(
        """
        SELECT * FROM app_logs
        WHERE timestamp BETWEEN :from AND :to
          AND (:type IS NULL OR type = :type)
          AND (:level IS NULL OR level = :level)
          AND (:query IS NULL OR title LIKE '%' || :query || '%' OR message LIKE '%' || :query || '%'
               OR detail LIKE '%' || :query || '%' OR tcgdexId LIKE '%' || :query || '%')
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """,
    )
    fun observe(from: Long, to: Long, type: String?, level: String?, query: String?, limit: Int): Flow<List<AppLogEntity>>

    @Query("SELECT type, COUNT(*) AS total FROM app_logs GROUP BY type")
    fun observeCountByType(): Flow<List<AppLogTypeCount>>

    @Query("DELETE FROM app_logs WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)

    /** Mantém só os [keep] mais recentes. */
    @Query("DELETE FROM app_logs WHERE id NOT IN (SELECT id FROM app_logs ORDER BY id DESC LIMIT :keep)")
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM app_logs")
    suspend fun deleteAll()
}

data class AppLogTypeCount(val type: String, val total: Int)

@Dao
interface CardDataDao {
    @Query("SELECT * FROM card_data_cache WHERE tcgdexId = :tcgdexId AND languageCode = :languageCode LIMIT 1")
    suspend fun get(tcgdexId: String, languageCode: String): CardDataCacheEntity?

    @Upsert
    suspend fun upsert(entity: CardDataCacheEntity)

    @Query("SELECT * FROM api_quota_state WHERE api = :api LIMIT 1")
    suspend fun getQuota(api: String): ApiQuotaStateEntity?

    @Upsert
    suspend fun upsertQuota(entity: ApiQuotaStateEntity)

    @Query("SELECT * FROM api_quota_state WHERE api = :api LIMIT 1")
    fun observeQuota(api: String): Flow<ApiQuotaStateEntity?>
}
