package br.com.pokescan.inventory.data.inventory.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.upsertSummingStock
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import br.com.pokescan.inventory.domain.inventory.MarkItemReviewedUseCase
import br.com.pokescan.inventory.domain.inventory.NormalizeSkusUseCase
import br.com.pokescan.inventory.domain.inventory.logging.NoOpAppLogger
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameData
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SKU sempre de acordo com os dados da carta: ao revisar e nos itens já gravados (abertura do app). */
@RunWith(RobolectricTestRunner::class)
class SkuNormalizationTest {

    private lateinit var db: PokeScanDatabase
    private lateinit var repo: RoomInventoryRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PokeScanDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomInventoryRepository(
            db, db.batchDao(), db.scannedCardItemDao(), db.recognitionCandidateDao(), db.catalogDao(),
            LatinNameResolver(LatinNameData.EMPTY),
        )
        runBlocking {
            db.batchDao().upsert(InventoryBatchEntity(id = "b1", name = "Lote", sourceType = "CAMERA", createdAt = 1, updatedAt = 1))
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `revisar troca o SKU provisorio pelo da carta`() = runBlocking {
        item("i1", "ME06-065", "ME06-065-PEA240297-PT-NRM-NM", "NEEDS_REVIEW")

        val ficou = MarkItemReviewedUseCase(repo, ClockProvider { 5L }).execute("i1")

        assertThat(ficou).isEqualTo("i1")
        val salvo = repo.getItemById("i1")!!
        assertThat(salvo.sku).isEqualTo("ME06-065-PT-NRM-NM")
        assertThat(salvo.reviewStatus.name).isEqualTo("CONFIRMED")
    }

    @Test
    fun `revisar soma com a copia igual do mesmo lote`() = runBlocking {
        item("pronta", "ME06-065", "ME06-065-PT-NRM-NM", "AUTO_APPROVED", stock = 2)
        item("i1", "ME06-065", "ME06-065-PEA240297-PT-NRM-NM", "NEEDS_REVIEW")

        val ficou = MarkItemReviewedUseCase(repo, ClockProvider { 5L }).execute("i1")

        assertThat(ficou).isEqualTo("pronta")
        assertThat(repo.getItemById("i1")).isNull()
        val somada = repo.getItemById("pronta")!!
        assertThat(somada.stock).isEqualTo(3)
        assertThat(somada.reviewStatus.name).isEqualTo("CONFIRMED")
    }

    @Test
    fun `abertura ajusta revisadas antigas, soma duplicadas e nao mexe no resto`() = runBlocking {
        item("pronta", "ME06-065", "ME06-065-PT-NRM-NM", "AUTO_APPROVED")
        item("rev1", "ME06-065", "ME06-065-PAAAAAAAA-PT-NRM-NM", "CONFIRMED") // soma na "pronta"
        item("rev2", "ME04-041", "ME04-041-PBBBBBBBB-PT-NRM-NM", "CONFIRMED") // só troca o SKU
        item("mao", "ME04-050", "MEU-SKU", "CONFIRMED", manual = true) // editado à mão: fica
        item("pend", "ME04-060", "ME04-060-PCCCCCCCC-PT-NRM-NM", "NEEDS_REVIEW") // pendente: fica
        item("unid", "UNIDENTIFIED", "UNIDENTIFIED-PDDDDDDDD-PT-NRM-NM", "UNIDENTIFIED") // fica

        val backfill = SkuBackfill(NormalizeSkusUseCase(repo), NoOpAppLogger, Dispatchers.Unconfined)
        val resumo = backfill.run()

        assertThat(resumo).isEqualTo(NormalizeSkusUseCase.Summary(ajustados = 1, somados = 1))
        val itens = db.scannedCardItemDao().listAll().associateBy { it.id }
        assertThat(itens.keys).containsExactly("pronta", "rev2", "mao", "pend", "unid")
        assertThat(itens.getValue("pronta").stock).isEqualTo(2)
        assertThat(itens.getValue("pronta").reviewStatus).isEqualTo("CONFIRMED")
        assertThat(itens.getValue("rev2").sku).isEqualTo("ME04-041-PT-NRM-NM")
        assertThat(itens.getValue("mao").sku).isEqualTo("MEU-SKU")
        assertThat(itens.getValue("pend").sku).isEqualTo("ME04-060-PCCCCCCCC-PT-NRM-NM")
        assertThat(itens.getValue("unid").sku).isEqualTo("UNIDENTIFIED-PDDDDDDDD-PT-NRM-NM")

        // Idempotente.
        assertThat(backfill.run()).isEqualTo(NormalizeSkusUseCase.Summary(0, 0))
    }

    private suspend fun item(
        id: String,
        tcgdexId: String,
        sku: String,
        status: String,
        stock: Int = 1,
        manual: Boolean = false,
    ) {
        db.scannedCardItemDao().upsertSummingStock(
            id = id, batchId = "b1", tcgdexId = tcgdexId, sku = sku, skuManuallyEdited = if (manual) 1 else 0,
            name = "Carta $id", expansion = null, cardNumber = null, rarity = null, tcgdexImageUrl = null,
            language = "Português", languageCode = "pt", condition = "NM", cardVersion = "NORMAL", stock = stock,
            price = null, costPrice = null, localPhotoUri = null, confidenceScore = 90, reviewStatus = status,
            createdAt = 1, updatedAt = 1, originalName = null,
        )
    }
}
