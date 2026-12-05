package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReprocessamentoTest {

    private fun item(id: String, foto: String, criado: Long, lote: String = "b1") = ScannedCardItem(
        id = id, batchId = lote, tcgdexId = "sv01-001", sku = "SKU-$id", name = "Sprigatito",
        localPhotoUri = foto, reviewStatus = ReviewStatus.AUTO_APPROVED, createdAt = criado, updatedAt = criado,
    )

    @Test
    fun `acha o item novo pela mesma foto`() {
        val itens = listOf(item("velho", "file:///a.jpg", 1), item("novo", "file:///a.jpg", 10))

        assertThat(itemReprocessado(itens, "file:///a.jpg", desde = 5, loteId = "b1")?.id).isEqualTo("novo")
    }

    @Test
    fun `foto levada para a pasta do lote ainda acha o item novo do mesmo lote`() {
        val itens = listOf(
            item("outro-lote", "content://media/9", 12, lote = "b2"),
            item("novo", "content://media/7", 10),
            item("depois", "content://media/8", 15),
        )

        assertThat(itemReprocessado(itens, "file:///scans/b1/a.jpg", desde = 5, loteId = "b1")?.id).isEqualTo("novo")
        assertThat(itemReprocessado(itens, "file:///scans/b1/a.jpg", desde = 5, loteId = null)).isNull()
    }
}
