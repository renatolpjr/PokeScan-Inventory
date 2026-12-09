package br.com.pokescan.inventory.data.inventory.csv

import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.ScannedCardItem
import br.com.pokescan.inventory.data.inventory.repository.toCsvInput
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Coluna `name` do CSV: nome + numeração completa ("Excadrill (079/071)"). */
class CsvNameColumnTest {

    private fun item(name: String, cardNumber: String?) = ScannedCardItem(
        id = "i1",
        batchId = "b1",
        tcgdexId = "SV5M-079",
        sku = "SV5M-079-JA-NM-NORMAL",
        name = name,
        cardVersion = CardVersion.NORMAL,
        condition = Condition.NM,
        stock = 1,
        confidenceScore = 70,
        reviewStatus = ReviewStatus.CONFIRMED,
        cardNumber = cardNumber,
        createdAt = 1,
        updatedAt = 1,
    )

    @Test
    fun `name leva a numeracao completa do catalogo e cardNumber continua so a numeracao`() {
        val linha = item("Excadrill", "79/71").toCsvInput(
            price = null,
            identity = CardIdentity(setName = "Cyber Judge", setCode = "SV5M", fullNumber = "079/071"),
        )
        assertThat(linha.name).isEqualTo("Excadrill (079/071)")
        assertThat(linha.cardNumber).isEqualTo("079/071")
    }

    @Test
    fun `sem catalogo usa a numeracao do item e sem numeracao fica so o nome`() {
        assertThat(item("Pikachu", "036/103").toCsvInput(null, null).name).isEqualTo("Pikachu (036/103)")
        assertThat(item("Carta não identificada", null).toCsvInput(null, null).name).isEqualTo("Carta não identificada")
    }

    @Test
    fun `exportado no CSV completo`() {
        val bytes = CsvExporter().export(
            listOf(item("Excadrill", "079/071").toCsvInput(null, null)),
            ExportSettings(csvMode = CsvMode.COMPLETO),
        )
        assertThat(String(bytes, Charsets.UTF_8)).contains("Excadrill (079/071)")
    }
}
