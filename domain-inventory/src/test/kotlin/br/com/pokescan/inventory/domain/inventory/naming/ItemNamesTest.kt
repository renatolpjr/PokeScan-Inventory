package br.com.pokescan.inventory.domain.inventory.naming

import br.com.pokescan.inventory.core.model.ScannedCardItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ItemNamesTest {

    private val resolver = LatinNameResolver(
        LatinNameData(
            species = mapOf("リザードン" to "Charizard", "噴火龍" to "Charizard"),
            cardsEnglish = emptyMap(),
            cardsLocal = emptyMap(),
        ),
    )

    private fun item(name: String, original: String? = null, lang: String = "ja") = ScannedCardItem(
        id = "i1", batchId = "b1", tcgdexId = "SV2a-006", sku = "SKU", name = name,
        languageCode = lang, createdAt = 1, updatedAt = 1, originalName = original,
    )

    @Test
    fun `nome em ideogramas vira latino e o impresso vai para originalName`() {
        val out = ItemNames.normalize(item("リザードンex"), "リザードンex", "Charizard ex", resolver)
        assertThat(out.name).isEqualTo("Charizard ex")
        assertThat(out.originalName).isEqualTo("リザードンex")
    }

    @Test
    fun `sem nome latino no catalogo usa o resolvedor`() {
        val out = ItemNames.normalize(item("リザードンex"), null, null, resolver)
        assertThat(out.name).isEqualTo("Charizard ex")
        assertThat(out.originalName).isEqualTo("リザードンex")
    }

    @Test
    fun `nome latino digitado fica e o original vem do catalogo`() {
        val out = ItemNames.normalize(item("Charizard ex (promo)"), "リザードンex", "Charizard ex", resolver)
        assertThat(out.name).isEqualTo("Charizard ex (promo)")
        assertThat(out.originalName).isEqualTo("リザードンex")
    }

    @Test
    fun `carta trocada para uma em portugues perde o original antigo`() {
        val out = ItemNames.normalize(item("Liepard", original = "レパルダス", lang = "pt"), "Liepard", null, resolver)
        assertThat(out.name).isEqualTo("Liepard")
        assertThat(out.originalName).isNull()
    }

    @Test
    fun `fora do catalogo mantem o original que ja tinha`() {
        val out = ItemNames.normalize(item("Charizard ex", original = "リザードンex"), null, null, resolver)
        assertThat(out.originalName).isEqualTo("リザードンex")
    }

    @Test
    fun `chines da PokeWallet ja vem em ingles e nao ganha original`() {
        val out = ItemNames.normalize(item("Eevee ex", lang = "zh-tw"), "Eevee ex", null, resolver)
        assertThat(out.name).isEqualTo("Eevee ex")
        assertThat(out.originalName).isNull()
    }

    @Test
    fun `nome mostrado e exportado e nome mais a numeracao`() {
        assertThat(ItemNames.displayName("Excadrill", "079/071")).isEqualTo("Excadrill (079/071)")
        assertThat(ItemNames.displayName("Pikachu", "036")).isEqualTo("Pikachu (036)") // sem total
        assertThat(ItemNames.displayName("Carta não identificada", null)).isEqualTo("Carta não identificada")
        assertThat(ItemNames.displayName("Pikachu", "  ")).isEqualTo("Pikachu")
        assertThat(ItemNames.displayName("", "079/071")).isEqualTo("(079/071)")
        // Numeração já digitada no nome não se repete.
        assertThat(ItemNames.displayName("Excadrill (079/071)", "079/071")).isEqualTo("Excadrill (079/071)")
        assertThat(ItemNames.displayName(" Gourgeist ex ", " 041/086 ")).isEqualTo("Gourgeist ex (041/086)")
    }

    @Test
    fun `nome sem a numeracao no fim`() {
        assertThat(ItemNames.nameWithoutNumber("Excadrill (079/071)", "079/071")).isEqualTo("Excadrill")
        assertThat(ItemNames.nameWithoutNumber("Excadrill", "079/071")).isEqualTo("Excadrill")
        // Numeração antiga (o número mudou depois) também sai.
        assertThat(ItemNames.nameWithoutNumber("Excadrill (079/070)", "079/071")).isEqualTo("Excadrill")
        assertThat(ItemNames.nameWithoutNumber("Pikachu (TG05/TG30)", null)).isEqualTo("Pikachu")
        // Outros parênteses ficam.
        assertThat(ItemNames.nameWithoutNumber("Charizard ex (151)", "006/165")).isEqualTo("Charizard ex (151)")
        assertThat(ItemNames.nameWithoutNumber("(079/071)", "079/071")).isEqualTo("(079/071)")
    }
}
