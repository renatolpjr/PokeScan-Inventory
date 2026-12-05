package br.com.pokescan.inventory.core.database

import br.com.pokescan.inventory.core.database.dao.upsertSummingStock
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScannedCardItemDaoTest {

    private lateinit var db: PokeScanDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PokeScanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `insere e deduplica somando stock por lote e sku`() = runBlocking {
        val batchDao = db.batchDao()
        val dao = db.scannedCardItemDao()
        batchDao.upsert(batch("b1"))

        dao.upsertSummingStock(
            id = "i1",
            batchId = "b1",
            tcgdexId = "sv01-001",
            sku = "SV01-001",
            skuManuallyEdited = 0,
            name = "Bulbasaur",
            expansion = null,
            cardNumber = null,
            rarity = null,
            tcgdexImageUrl = null,
            language = "Português",
            languageCode = "pt",
            condition = "NM",
            cardVersion = "NORMAL",
            stock = 1,
            price = null,
            costPrice = null,
            localPhotoUri = null,
            confidenceScore = 0,
            reviewStatus = "NEEDS_REVIEW",
            createdAt = 1,
            updatedAt = 1,
        )
        dao.upsertSummingStock(
            id = "i2",
            batchId = "b1",
            tcgdexId = "sv01-001",
            sku = "SV01-001",
            skuManuallyEdited = 0,
            name = "Bulbasaur",
            expansion = null,
            cardNumber = null,
            rarity = null,
            tcgdexImageUrl = null,
            language = "Português",
            languageCode = "pt",
            condition = "NM",
            cardVersion = "NORMAL",
            stock = 2,
            price = null,
            costPrice = null,
            localPhotoUri = null,
            confidenceScore = 0,
            reviewStatus = "NEEDS_REVIEW",
            createdAt = 2,
            updatedAt = 2,
        )

        val items = dao.getByBatch("b1")
        assertThat(items).hasSize(1)
        assertThat(items.single().stock).isEqualTo(3)
        assertThat(dao.countByBatchAndSku("b1", "SV01-001")).isEqualTo(1)
    }

    @Test
    fun `mesmo sku em lotes diferentes nao soma`() = runBlocking {
        val batchDao = db.batchDao()
        val dao = db.scannedCardItemDao()
        batchDao.upsert(batch("b1"))
        batchDao.upsert(batch("b2"))

        dao.upsertSummingStock(
            id = "i1", batchId = "b1", tcgdexId = "sv01-001", sku = "SV01-001", skuManuallyEdited = 0,
            name = "Bulbasaur", expansion = null, cardNumber = null, rarity = null, tcgdexImageUrl = null,
            language = "Português", languageCode = "pt", condition = "NM", cardVersion = "NORMAL",
            stock = 1, price = null, costPrice = null, localPhotoUri = null, confidenceScore = 0,
            reviewStatus = "NEEDS_REVIEW", createdAt = 1, updatedAt = 1,
        )
        dao.upsertSummingStock(
            id = "i2", batchId = "b2", tcgdexId = "sv01-001", sku = "SV01-001", skuManuallyEdited = 0,
            name = "Bulbasaur", expansion = null, cardNumber = null, rarity = null, tcgdexImageUrl = null,
            language = "Português", languageCode = "pt", condition = "NM", cardVersion = "NORMAL",
            stock = 4, price = null, costPrice = null, localPhotoUri = null, confidenceScore = 0,
            reviewStatus = "NEEDS_REVIEW", createdAt = 1, updatedAt = 1,
        )

        assertThat(dao.sumStockByBatch("b1")).isEqualTo(1)
        assertThat(dao.sumStockByBatch("b2")).isEqualTo(4)
    }

    @Test
    fun `cascade delete remove itens ao deletar lote`() = runBlocking {
        val batchDao = db.batchDao()
        val dao = db.scannedCardItemDao()
        batchDao.upsert(batch("b1"))

        dao.upsertSummingStock(
            id = "i1", batchId = "b1", tcgdexId = "sv01-001", sku = "SV01-001", skuManuallyEdited = 0,
            name = "Bulbasaur", expansion = null, cardNumber = null, rarity = null, tcgdexImageUrl = null,
            language = "Português", languageCode = "pt", condition = "NM", cardVersion = "NORMAL",
            stock = 1, price = null, costPrice = null, localPhotoUri = null, confidenceScore = 0,
            reviewStatus = "NEEDS_REVIEW", createdAt = 1, updatedAt = 1,
        )

        batchDao.deleteById("b1")

        assertThat(dao.getByBatch("b1")).isEmpty()
    }

    @Test
    fun `troca so a foto do item quando ela vai para a pasta do lote`() = runBlocking {
        db.batchDao().upsert(batch("b1"))
        val dao = db.scannedCardItemDao()
        dao.upsertSummingStock(
            id = "i1", batchId = "b1", tcgdexId = "sv01-001", sku = "SV01-001-PT-NRM-NM", skuManuallyEdited = 0,
            name = "Bulbasaur", expansion = "Escarlate e Violeta", cardNumber = "001/198", rarity = null,
            tcgdexImageUrl = null, language = "Português", languageCode = "pt", condition = "NM", cardVersion = "NORMAL",
            stock = 2, price = 9.9, costPrice = null, localPhotoUri = "file:///data/scans/b1/8f1c.jpg",
            confidenceScore = 92, reviewStatus = "AUTO_APPROVED", createdAt = 1, updatedAt = 1,
        )

        dao.updatePhotoUri("i1", "content://media/external_primary/images/media/42")

        val item = dao.getById("i1")!!
        assertThat(item.localPhotoUri).isEqualTo("content://media/external_primary/images/media/42")
        assertThat(item.sku).isEqualTo("SV01-001-PT-NRM-NM")
        assertThat(item.stock).isEqualTo(2)
        assertThat(item.price).isEqualTo(9.9)
        assertThat(item.updatedAt).isEqualTo(1)
    }

    private fun batch(id: String) = InventoryBatchEntity(
        id = id,
        name = "Lote $id",
        status = "OPEN",
        sourceType = "CAMERA",
        totalItems = 0,
        reviewedItems = 0,
        notes = null,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
