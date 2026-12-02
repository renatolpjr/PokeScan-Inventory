package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BuildSkuUseCaseTest {
    private val sut = BuildSkuUseCase()

    @Test
    fun `gera sku para todas combinacoes de versao e condicao`() {
        val versions = CardVersion.entries
        val conditions = Condition.entries

        versions.forEach { version ->
            conditions.forEach { condition ->
                val sku = sut.execute(
                    tcgdexId = "sv03.5-001",
                    languageCode = "pt",
                    cardVersion = version,
                    condition = condition,
                    skuManuallyEdited = false,
                    currentSku = null,
                )
                assertThat(sku).contains("SV03.5-001-PT")
                assertThat(sku).endsWith("-${condition.name}")
                assertThat(sku).isEqualTo(sku.uppercase())
            }
        }
    }

    @Test
    fun `preserva hifen e promo ids`() {
        val sku = sut.execute(
            tcgdexId = "svp-051",
            languageCode = "pt",
            cardVersion = CardVersion.PROMO,
            condition = Condition.NM,
            skuManuallyEdited = false,
            currentSku = null,
        )

        assertThat(sku).isEqualTo("SVP-051-PT-PRO-NM")
    }

    @Test
    fun `nao recalcula sku quando editado manualmente`() {
        val sku = sut.execute(
            tcgdexId = "sv01-001",
            languageCode = "pt",
            cardVersion = CardVersion.NORMAL,
            condition = Condition.NM,
            skuManuallyEdited = true,
            currentSku = "CUSTOM-001",
        )

        assertThat(sku).isEqualTo("CUSTOM-001")
    }
}
