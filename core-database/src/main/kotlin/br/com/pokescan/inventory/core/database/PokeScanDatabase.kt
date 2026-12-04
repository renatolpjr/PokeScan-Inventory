package br.com.pokescan.inventory.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.PrintedCodeMapDao
import br.com.pokescan.inventory.core.database.dao.RecognitionCandidateDao
import br.com.pokescan.inventory.core.database.dao.ScanQueueDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.dao.VisionEmbeddingDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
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
    ],
    version = 2,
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

    companion object {
        /**
         * v2: motivo da não identificação no item. `ALTER TABLE ... ADD COLUMN` funciona em todo
         * SQLite do minSdk (Android 8+); a coluna é anulável e sem default, como a entidade.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scanned_card_items ADD COLUMN recognitionIssue TEXT")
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
