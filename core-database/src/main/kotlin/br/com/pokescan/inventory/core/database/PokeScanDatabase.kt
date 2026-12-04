package br.com.pokescan.inventory.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import br.com.pokescan.inventory.core.database.dao.AppLogDao
import br.com.pokescan.inventory.core.database.dao.CardDataDao
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.dao.PrintedCodeMapDao
import br.com.pokescan.inventory.core.database.dao.RecognitionCandidateDao
import br.com.pokescan.inventory.core.database.dao.ScanQueueDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.dao.VisionEmbeddingDao
import br.com.pokescan.inventory.core.database.entity.ApiQuotaStateEntity
import br.com.pokescan.inventory.core.database.entity.AppLogEntity
import br.com.pokescan.inventory.core.database.entity.CardDataCacheEntity
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import br.com.pokescan.inventory.core.database.entity.MarketPriceEntity
import br.com.pokescan.inventory.core.database.entity.MypSetFormatEntity
import br.com.pokescan.inventory.core.database.entity.PrintedCodeMapEntity
import br.com.pokescan.inventory.core.database.entity.RecognitionCandidateEntity
import br.com.pokescan.inventory.core.database.entity.ScanQueueEntryEntity
import br.com.pokescan.inventory.core.database.entity.ScannedCardItemEntity
import br.com.pokescan.inventory.core.database.entity.VisionEmbeddingEntity
import org.json.JSONArray

@Database(
    entities = [
        InventoryBatchEntity::class,
        ScannedCardItemEntity::class,
        CatalogSetEntity::class,
        CatalogCardEntity::class,
        PrintedCodeMapEntity::class,
        RecognitionCandidateEntity::class,
        VisionEmbeddingEntity::class,
        ScanQueueEntryEntity::class,
        MypSetFormatEntity::class,
        MarketPriceEntity::class,
        AppLogEntity::class,
        CardDataCacheEntity::class,
        ApiQuotaStateEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class PokeScanDatabase : RoomDatabase() {
    abstract fun batchDao(): BatchDao
    abstract fun scannedCardItemDao(): ScannedCardItemDao
    abstract fun catalogDao(): CatalogDao
    abstract fun printedCodeMapDao(): PrintedCodeMapDao
    abstract fun recognitionCandidateDao(): RecognitionCandidateDao
    abstract fun visionEmbeddingDao(): VisionEmbeddingDao
    abstract fun scanQueueDao(): ScanQueueDao
    abstract fun marketPriceDao(): MarketPriceDao
    abstract fun appLogDao(): AppLogDao
    abstract fun cardDataDao(): CardDataDao

    companion object {
        /** Todas as migrações, em ordem. Use esta lista no builder e nos testes. */
        val ALL_MIGRATIONS: Array<Migration> by lazy {
            arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
        }

        /**
         * v6: nome latino das cartas japonesas/chinesas. `catalog_cards.latinName` (calculado na
         * sincronização) e `scanned_card_items.originalName` (o nome em ideogramas; `name` passa a
         * ser o latino). As colunas entram vazias: o `LatinNameBackfill` preenche catálogo e itens já
         * salvos na abertura do app (o cálculo usa o dicionário do asset, fora do alcance do SQL).
         * Itens japoneses/chineses já guardam aqui o nome impresso, para não perdê-lo.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog_cards ADD COLUMN latinName TEXT")
                db.execSQL("ALTER TABLE scanned_card_items ADD COLUMN originalName TEXT")
                db.execSQL(
                    "UPDATE scanned_card_items SET originalName = name " +
                        "WHERE languageCode IN ('ja', 'zh-tw', 'zh-cn', 'zh', 'ko', 'th') AND tcgdexId NOT LIKE 'pw-%'",
                )
            }
        }

        /**
         * v2: motivo da não identificação no item. `ALTER TABLE ... ADD COLUMN` funciona em todo
         * SQLite do minSdk (Android 8+); a coluna é anulável e sem default, como a entidade.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scanned_card_items ADD COLUMN recognitionIssue TEXT")
            }
        }

        /** v3: preços do MYP Cards e formatos de código aprendidos por coleção. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `myp_set_formats` (
                        `setId` TEXT NOT NULL, `editionCode` TEXT, `codePrefix` TEXT,
                        `numberWidth` INTEGER, `totalSuffix` TEXT, `lowercaseLetters` INTEGER NOT NULL,
                        `successes` INTEGER NOT NULL,
                        `failures` INTEGER NOT NULL, `source` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`setId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `market_prices` (
                        `tcgdexId` TEXT NOT NULL, `languageCode` TEXT NOT NULL, `status` TEXT NOT NULL,
                        `minPrice` REAL, `avgPrice` REAL, `maxPrice` REAL, `currency` TEXT NOT NULL,
                        `mypProductId` INTEGER, `mypCardCode` TEXT, `productUrl` TEXT, `detail` TEXT,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tcgdexId`, `languageCode`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /** v4: origem do preço do item (MYP x digitado) e registros do app (Ajustes → Registros). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scanned_card_items ADD COLUMN priceFromMarket INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `timestamp` INTEGER NOT NULL,
                        `level` TEXT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL,
                        `message` TEXT NOT NULL, `detail` TEXT, `tcgdexId` TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_logs_timestamp` ON `app_logs` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_logs_type_timestamp` ON `app_logs` (`type`, `timestamp`)")
            }
        }

        /** v5: cache de dados de carta (TCGdex/PokéWallet) e estado do limitador das APIs. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `card_data_cache` (
                        `tcgdexId` TEXT NOT NULL, `languageCode` TEXT NOT NULL, `origin` TEXT NOT NULL,
                        `name` TEXT NOT NULL, `setName` TEXT, `setCode` TEXT, `number` TEXT,
                        `printedTotal` INTEGER, `rarity` TEXT, `imageUrl` TEXT, `hp` INTEGER,
                        `types` TEXT NOT NULL, `attacks` TEXT NOT NULL, `externalId` TEXT,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tcgdexId`, `languageCode`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `api_quota_state` (
                        `api` TEXT NOT NULL, `hourWindowStart` INTEGER NOT NULL, `hourCount` INTEGER NOT NULL,
                        `dayWindowStart` INTEGER NOT NULL, `dayCount` INTEGER NOT NULL,
                        `consecutiveFailures` INTEGER NOT NULL, `openUntil` INTEGER NOT NULL,
                        `reportedRemainingHour` INTEGER, `reportedRemainingDay` INTEGER,
                        PRIMARY KEY(`api`)
                    )
                    """.trimIndent(),
                )
            }
        }
    }

    class SeedPrintedCodesCallback(private val context: Context) : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            val json = context.assets.open("printed_codes_pt-br.json").bufferedReader().use { it.readText() }
            val array = JSONArray(json)
            val now = System.currentTimeMillis()
            db.beginTransaction()
            try {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val printedCode = item.getString("printedCode")
                    val lang = item.getString("lang")
                    val setId = item.getString("setId")
                    val confidence = item.optDouble("confidence", 1.0)
                    val source = item.optString("source", "SEED")

                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO catalog_sets(
                            id, lang, name, serieId, serieName, printedTotal, total,
                            releaseDate, symbolUrl, logoUrl, printedCode, syncedAt
                        ) VALUES(?, ?, ?, NULL, NULL, NULL, NULL, NULL, NULL, NULL, ?, ?)
                        """.trimIndent(),
                        arrayOf(setId, lang, setId, printedCode, now),
                    )

                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO printed_code_map(
                            printedCode, lang, setId, confidence, source, updatedAt
                        ) VALUES(?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(printedCode, lang, setId, confidence, source, now),
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
