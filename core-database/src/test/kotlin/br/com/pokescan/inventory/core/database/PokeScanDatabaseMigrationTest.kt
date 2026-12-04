package br.com.pokescan.inventory.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Valida cada migração contra os schemas exportados em `core-database/schemas` e garante que o
 * inventário do usuário sobrevive à atualização do app (v1 → versão atual).
 */
@RunWith(RobolectricTestRunner::class)
class PokeScanDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        PokeScanDatabase::class.java,
    )

    @Test
    fun `cada migracao gera exatamente o schema exportado`() {
        for (from in 1 until VERSAO_ATUAL) {
            val nome = "migracao-$from.db"
            helper.createDatabase(nome, from).close()
            val migracao = PokeScanDatabase.ALL_MIGRATIONS.single { it.startVersion == from }
            helper.runMigrationsAndValidate(nome, from + 1, true, migracao).close()
        }
    }

    @Test
    fun `migrar da v1 ate a atual preserva lotes e cartas`() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO inventory_batches (id, name, status, sourceType, totalItems, reviewedItems, notes, createdAt, updatedAt) " +
                    "VALUES ('b1', 'Lote 1', 'OPEN', 'CAMERA', 1, 0, NULL, 1, 1)",
            )
            execSQL(
                "INSERT INTO scanned_card_items (id, batchId, tcgdexId, sku, skuManuallyEdited, name, expansion, cardNumber, " +
                    "rarity, tcgdexImageUrl, language, languageCode, condition, cardVersion, stock, price, costPrice, " +
                    "localPhotoUri, confidenceScore, reviewStatus, createdAt, updatedAt) " +
                    "VALUES ('i1', 'b1', 'sv01-001', 'SV01-001', 0, 'Bulbasaur', 'Escarlate e Violeta', '001/198', " +
                    "NULL, NULL, 'Português', 'pt', 'NM', 'NORMAL', 3, 12.5, NULL, NULL, 92, 'CONFIRMED', 1, 1)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, VERSAO_ATUAL, true, *PokeScanDatabase.ALL_MIGRATIONS)

        db.query("SELECT name, stock, price, priceFromMarket, recognitionIssue FROM scanned_card_items WHERE id = 'i1'").use { c ->
            assertThat(c.moveToFirst()).isTrue()
            assertThat(c.getString(0)).isEqualTo("Bulbasaur")
            assertThat(c.getInt(1)).isEqualTo(3)
            assertThat(c.getDouble(2)).isEqualTo(12.5)
            assertThat(c.getInt(3)).isEqualTo(0)
            assertThat(c.isNull(4)).isTrue()
        }
        db.query("SELECT COUNT(*) FROM inventory_batches").use { c ->
            c.moveToFirst()
            assertThat(c.getInt(0)).isEqualTo(1)
        }
        db.close()
    }

    @Test
    fun `room abre o banco migrado com a lista ALL_MIGRATIONS`() {
        helper.createDatabase(TEST_DB, 1).close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.databaseBuilder(context, PokeScanDatabase::class.java, TEST_DB)
            .addMigrations(*PokeScanDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        // Abrir força a migração e a validação do Room (lança se faltar alguma etapa).
        room.openHelper.writableDatabase
        assertThat(room.openHelper.writableDatabase.version).isEqualTo(VERSAO_ATUAL)
        room.close()
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
        const val VERSAO_ATUAL = 5
    }
}
