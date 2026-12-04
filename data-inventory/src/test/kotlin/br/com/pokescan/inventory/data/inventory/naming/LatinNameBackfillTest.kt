package br.com.pokescan.inventory.data.inventory.naming

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.upsertSummingStock
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.database.entity.InventoryBatchEntity
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.data.inventory.repository.RoomInventoryRepository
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
import java.io.File

/** Cartas salvas antes da v6 ganham o nome latino; o inventário (13 cartas no S24) não muda de tamanho. */
@RunWith(RobolectricTestRunner::class)
class LatinNameBackfillTest {

    private lateinit var db: PokeScanDatabase
    private val resolver = LatinNameResolver(
        { File("../data/data-recognition/src/main/assets/latin_names.tsv").useLines { LatinNameData.parse(it) } },
    )

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PokeScanDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private fun backfill() = LatinNameBackfill(db.catalogDao(), db.scannedCardItemDao(), resolver, Dispatchers.Unconfined)

    @Test
    fun `preenche itens antigos`() = runBlocking {
        seedCatalog()
        db.batchDao().upsert(InventoryBatchEntity(id = "b1", name = "Lote", sourceType = "CAMERA", createdAt = 1, updatedAt = 1))
        val dao = db.scannedCardItemDao()
        // Como a migração 5→6 deixa: nome impresso nos dois campos (japonês) ou só no nome.
        item("i-ja", "SV2a-006", "リザードンex", "ja", original = "リザードンex")
        item("i-tr", "SV2a-196", "エリカの招待", "ja", original = "エリカの招待")
        item("i-pt", "sv01-001", "Bulbasaur", "pt")
        item("i-pw", "pw-1", "Eevee ex", "zh-tw", original = "Eevee ex")

        val summary = backfill().run()

        val items = dao.listAll().associateBy { it.id }
        assertThat(items).hasSize(4)
        assertThat(items.getValue("i-ja").name).isEqualTo("Charizard ex")
        assertThat(items.getValue("i-ja").originalName).isEqualTo("リザードンex")
        assertThat(items.getValue("i-tr").name).isEqualTo("Undangan Erika")
        assertThat(items.getValue("i-tr").originalName).isEqualTo("エリカの招待")
        assertThat(items.getValue("i-pt").name).isEqualTo("Bulbasaur")
        assertThat(items.getValue("i-pt").originalName).isNull()
        assertThat(items.getValue("i-pw").originalName).isNull()
        assertThat(items.values.sumOf { it.stock }).isEqualTo(4)
        assertThat(db.catalogDao().findCardsByIds(listOf("SV2a-006"), "ja").single().latinName).isEqualTo("Charizard ex")
        assertThat(summary.items).isEqualTo(3)

        // Idempotente: a segunda rodada não muda nada.
        assertThat(backfill().run()).isEqualTo(LatinNameBackfill.Summary(catalogCards = 0, items = 0))
    }

    @Test
    fun `repositorio grava nome latino`() = runBlocking {
        seedCatalog()
        db.batchDao().upsert(InventoryBatchEntity(id = "b1", name = "Lote", sourceType = "CAMERA", createdAt = 1, updatedAt = 1))
        val repo = RoomInventoryRepository(
            db, db.batchDao(), db.scannedCardItemDao(), db.recognitionCandidateDao(), db.catalogDao(), resolver,
        )
        val id = repo.upsertScannedCardAndRefreshBatch(
            ScannedCardItem(
                id = "n1", batchId = "b1", tcgdexId = "SV2a-006", sku = "SV2A-006-JA", name = "リザードンex",
                language = "Japonês", languageCode = "ja", createdAt = 1, updatedAt = 1,
            ),
        )
        val saved = repo.getItemById(id)!!
        assertThat(saved.name).isEqualTo("Charizard ex")
        assertThat(saved.originalName).isEqualTo("リザードンex")

        // Edição manual com nome latino mantém o impresso.
        repo.updateItem(saved.copy(name = "Charizard ex (151)"))
        assertThat(repo.getItemById(id)!!.originalName).isEqualTo("リザードンex")
        assertThat(repo.getItemById(id)!!.name).isEqualTo("Charizard ex (151)")
    }

    private suspend fun seedCatalog() {
        val catalog = db.catalogDao()
        catalog.upsertSets(listOf(CatalogSetEntity(id = "SV2a", lang = "ja", name = "ポケモンカード151", syncedAt = 1)))
        catalog.upsertCards(
            listOf(
                CatalogCardEntity(id = "SV2a-006", lang = "ja", localId = "006", name = "リザードンex", setId = "SV2a", syncedAt = 1),
                CatalogCardEntity(id = "SV2a-196", lang = "ja", localId = "196", name = "エリカの招待", setId = "SV2a", syncedAt = 1),
            ),
        )
    }

    private suspend fun item(id: String, tcgdexId: String, name: String, lang: String, original: String? = null) {
        db.scannedCardItemDao().upsertSummingStock(
            id = id, batchId = "b1", tcgdexId = tcgdexId, sku = "SKU-$id", skuManuallyEdited = 0, name = name,
            expansion = null, cardNumber = null, rarity = null, tcgdexImageUrl = null, language = "x",
            languageCode = lang, condition = "NM", cardVersion = "NORMAL", stock = 1, price = null,
            costPrice = null, localPhotoUri = null, confidenceScore = 90, reviewStatus = "CONFIRMED",
            createdAt = 1, updatedAt = 1, originalName = original,
        )
    }
}
