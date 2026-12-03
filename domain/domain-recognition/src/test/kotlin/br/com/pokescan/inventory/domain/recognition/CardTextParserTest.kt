package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.OcrLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardTextParserTest {

    @Test
    fun `gourgeist ex com rodape grudado CRIEN041 barra 086`() {
        // Linhas lidas pelo OCR na foto real (posições aproximadas na carta recortada).
        val fields = CardTextParser.parse(
            listOf(
                OcrLine("STAGE1", 0.12f, 0.05f, 0.020f),
                OcrLine("Gourgeist ex", 0.33f, 0.07f, 0.040f),
                OcrLine("270", 0.78f, 0.07f, 0.045f),
                OcrLine("HP", 0.67f, 0.075f, 0.015f),
                OcrLine("Evolvesfrom Pumpkaboo", 0.30f, 0.11f, 0.015f),
                OcrLine("Horrifying Rondo", 0.45f, 0.62f, 0.025f),
                OcrLine("CRIEN041/086", 0.22f, 0.94f, 0.015f),
            ),
        )

        assertThat(fields.setCode).isEqualTo("CRI")
        assertThat(fields.languageCode).isEqualTo("en")
        assertThat(fields.cardNumber).isEqualTo("041")
        assertThat(fields.cardTotal).isEqualTo("086")
        assertThat(fields.footerMatched).isTrue()
        assertThat(fields.cardName).isEqualTo("Gourgeist ex")
        assertThat(fields.hp).isEqualTo("270")
    }

    @Test
    fun `liepard em portugues com PS e PT lido como PI`() {
        val fields = CardTextParser.parse(
            listOf(
                OcrLine("110", 0.80f, 0.05f, 0.040f),
                OcrLine("ESTAGIO1", 0.10f, 0.05f, 0.018f),
                OcrLine("Liepard", 0.28f, 0.06f, 0.035f),
                OcrLine("PS", 0.68f, 0.07f, 0.012f),
                OcrLine("Garra em Sequencia", 0.48f, 0.62f, 0.025f),
                OcrLine("DLRPI065/103", 0.20f, 0.93f, 0.014f),
                OcrLine("C2026 Pokemon/Nintendo/Creatures/GAMEFREAK", 0.5f, 0.97f, 0.010f),
            ),
        )

        assertThat(fields.setCode).isEqualTo("DLR")
        assertThat(fields.languageCode).isEqualTo("pt")
        assertThat(fields.cardNumber).isEqualTo("065")
        assertThat(fields.cardTotal).isEqualTo("103")
        assertThat(fields.cardName).isEqualTo("Liepard")
        assertThat(fields.hp).isEqualTo("110")
    }

    @Test
    fun `rodape com espacos e marca de regulamentacao`() {
        val fields = CardTextParser.parseFooter("Illus. Ken  SVI EN G 012/198 ●")!!
        assertThat(fields.setCode).isEqualTo("SVI")
        assertThat(fields.languageCode).isEqualTo("en")
        assertThat(fields.regulationMark).isEqualTo("G")
        assertThat(fields.cardNumber).isEqualTo("012")
    }

    @Test
    fun `promo e galeria`() {
        assertThat(CardTextParser.parseFooter("SVP EN 085")!!.let { it.setCode to it.cardNumber })
            .isEqualTo("SVP" to "085")
        assertThat(CardTextParser.parseFooter("SWSH051")!!.let { it.setCode to it.cardNumber })
            .isEqualTo("SWSH" to "051")

        val gallery = CardTextParser.parseText("Pikachu\nTG05/TG30")
        assertThat(gallery.cardNumber).isEqualTo("TG05")
        assertThat(gallery.cardTotal).isEqualTo("TG30")
    }

    @Test
    fun `era antiga sem sigla usa so o numero e o nome pelo PS`() {
        val fields = CardTextParser.parseText("BASICO Pikachu PS 60\nChoque do Trovao\n115/114")
        assertThat(fields.setCode).isNull()
        assertThat(fields.footerMatched).isFalse()
        assertThat(fields.cardNumber).isEqualTo("115")
        assertThat(fields.cardName).isEqualTo("Pikachu")
        assertThat(fields.hp).isEqualTo("60")
    }

    @Test
    fun `remove rotulos de estagio do nome`() {
        assertThat(CardTextParser.cleanName("ESTÁGIO 1 Raichu")).isEqualTo("Raichu")
        assertThat(CardTextParser.cleanName("BÁSICO Pikachu")).isEqualTo("Pikachu")
        assertThat(CardTextParser.cleanName("STAGE1 Gourgeist ex")).isEqualTo("Gourgeist ex")
        assertThat(CardTextParser.cleanName("1進化 ライチュウ")).isEqualTo("ライチュウ")
    }
}
