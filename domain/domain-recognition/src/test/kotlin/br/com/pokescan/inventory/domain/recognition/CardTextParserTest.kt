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

    @Test
    fun `pikachu chines 30th C com o C grudado no numero`() {
        // Rodapé real: [J] [30th C] 036/103 [Pikachu 20/30]; a foto leu "C036/103".
        for (footer in listOf("J 30th C036/103 20/30", "J 30th C 036/103 20/30", "30thC 036/103")) {
            val fields = CardTextParser.parse(
                listOf(
                    OcrLine("皮卡丘", 0.35f, 0.06f, 0.04f),
                    OcrLine(footer, 0.30f, 0.95f, 0.015f),
                ),
            )
            assertThat(fields.setCode).isEqualTo("30THC")
            assertThat(fields.cardNumber).isEqualTo("036")
            assertThat(fields.cardTotal).isEqualTo("103")
            assertThat(fields.languageCode).isEqualTo("zh-tw")
            assertThat(fields.footerMatched).isTrue()
            assertThat(fields.footerText).isEqualTo(footer)
        }
    }

    @Test
    fun `eevee ex chines csv9 5 C 246 barra 208`() {
        val fields = CardTextParser.parseText("伊布ex\nH csv9.5 C 246/208 SAR")
        assertThat(fields.setCode).isEqualTo("CSV9.5C")
        assertThat(fields.cardNumber).isEqualTo("246")
        assertThat(fields.cardTotal).isEqualTo("208")
        assertThat(fields.footerMatched).isTrue()
    }

    @Test
    fun `letra solta antes do numero sai mas prefixos de subcolecao ficam`() {
        assertThat(CardTextParser.parseText("xx C036/103").cardNumber).isEqualTo("036")
        val tg = CardTextParser.parseText("Illus. abc TG05/TG30")
        assertThat(tg.cardNumber).isEqualTo("TG05")
        assertThat(tg.cardTotal).isEqualTo("TG30")
        assertThat(CardTextParser.numberAndTotal("GG12", "GG70")).isEqualTo("GG12" to "GG70")
        assertThat(CardTextParser.numberAndTotal("C036", "103")).isEqualTo("036" to "103")
    }

    @Test
    fun `pikachu chines com marca e zero lidos tortos J301C o36 barra 103`() {
        // Texto real do OCR (04/12/2026, foto afbbf5ad): o selo "20/30" não pode virar o número.
        val fields = CardTextParser.parseText(
            "皮丘 全国圏茶No.0025鼠宝可多身高04m 体査 llus. Akira Komeyama 拠拠硬市直到出現反面 60ク J301C o36/103 (20/30 般類隊池有着小小的",
        )
        assertThat(fields.setCode).isEqualTo("J301C")
        assertThat(fields.cardNumber).isEqualTo("036")
        assertThat(fields.cardTotal).isEqualTo("103")
        assertThat(fields.languageCode).isEqualTo("zh-tw")
        // Sigla aproximada: o catálogo confirma pela semelhança, não o parser.
        assertThat(fields.footerMatched).isFalse()
    }

    @Test
    fun `marca aproximada so vale para texto chines`() {
        assertThat(CardTextParser.parseText("Illus. abc XY1C 036/103").setCode).isNull()
        assertThat(CardTextParser.isMostlyChinese("皮卡丘 充电冲刺 ゾ")).isTrue()
        assertThat(CardTextParser.isMostlyChinese("ピカチュウ でんき")).isFalse()
        assertThat(CardTextParser.fixNumberDigits("J301C o36/103")).isEqualTo("J301C 036/103")
        assertThat(CardTextParser.fixNumberDigits("Pikachu 60")).isEqualTo("Pikachu 60")
        assertThat(CardTextParser.fixNumberDigits("CS95C2461208SAR")).isEqualTo("CS95C246/208SAR")
        assertThat(CardTextParser.fixNumberDigits("246l208")).isEqualTo("246/208")
        // Não mexe em números que já têm barra nem em sequências maiores.
        assertThat(CardTextParser.fixNumberDigits("246/208")).isEqualTo("246/208")
        assertThat(CardTextParser.fixNumberDigits("12461208")).isEqualTo("12461208")
    }

    @Test
    fun `rodape ocidental continua igual`() {
        val fields = CardTextParser.parseText("CRI EN 041/086")
        assertThat(fields.setCode).isEqualTo("CRI")
        assertThat(fields.languageCode).isEqualTo("en")
        assertThat(fields.cardNumber).isEqualTo("041")
    }

    @Test
    fun `raridade impressa depois da numeracao do rodape`() {
        assertThat(CardTextParser.printedRarity("CSV9.5C 246/208 SAR")).isEqualTo("SAR")
        assertThat(CardTextParser.printedRarity("SV3a 065/062 AR")).isEqualTo("AR")
        assertThat(CardTextParser.printedRarity("036/103 (V20/30")).isNull()
        assertThat(CardTextParser.printedRarity("246/208 C2026")).isNull()
        assertThat(CardTextParser.printedRarity("246/208 XYZ")).isNull()
    }

    @Test
    fun `parse grava a raridade do rodape quando acha o numero`() {
        val fields = CardTextParser.parse(
            listOf(
                OcrLine("Eevee ex", 0.30f, 0.07f, 0.040f),
                OcrLine("CSV9.5C 246/208 SAR", 0.25f, 0.94f, 0.015f),
            ),
        )
        assertThat(fields.cardNumber).isNotNull()
        assertThat(fields.rarityCode).isEqualTo("SAR")
    }
    @Test
    fun `rodape japones com sigla de digitos e regulamentacao grudada`() {
        val fezandipiti = CardTextParser.parse(listOf(OcrLine("キチキギス", 0.4f, 0.06f, 0.04f), OcrLine("HSV6108/101 AR", 0.3f, 0.95f, 0.02f)))
        assertThat(fezandipiti.setCode).isEqualTo("HSV6")
        assertThat(fezandipiti.cardNumber).isEqualTo("108")
        assertThat(fezandipiti.cardTotal).isEqualTo("101")
        assertThat(fezandipiti.footerMatched).isTrue()

        val oricorio = CardTextParser.parseText("S12a 176/172")
        assertThat(oricorio.setCode).isEqualTo("S12A")
        assertThat(oricorio.cardNumber).isEqualTo("176")
    }

    @Test
    fun `numero sem barra no rodape vira numero e total`() {
        val medicham = CardTextParser.parse(
            listOf(
                OcrLine("チャーレム", 0.4f, 0.06f, 0.04f),
                OcrLine("M20 207193 AR ©2025 Pokémon/Nintendo", 0.4f, 0.96f, 0.02f),
            ),
        )
        assertThat(medicham.setCode).isEqualTo("M20")
        assertThat(medicham.cardNumber).isEqualTo("207")
        assertThat(medicham.cardTotal).isEqualTo("193")
        assertThat(medicham.rarityCode).isEqualTo("AR")
        // Fora da faixa do rodapé, seis dígitos colados não viram número.
        assertThat(CardTextParser.parse(listOf(OcrLine("Dano 120130", 0.5f, 0.5f, 0.02f))).cardNumber).isNull()
    }

    @Test
    fun `releitura do rodape trata todas as linhas como rodape`() {
        val fields = CardTextParser.parseFooterRegion(listOf(OcrLine("M2a 207193 AR", 0.5f, 0.5f, 0.3f)))
        assertThat(fields.cardNumber).isEqualTo("207")
        assertThat(fields.cardTotal).isEqualTo("193")
    }

    @Test
    fun `releitura do rodape acha numero colado na sigla com o copyright na mesma linha`() {
        // Oricorio S12a 176/172 (S24, 05/12/2026): só a variante binarizada leu o número.
        val fields = CardTextParser.parseFooterRegion(
            listOf(OcrLine("llvsTomokazoKomiyat 2aEL176172 AR O2022 Pokémon/Nintendo/Creatures/GAME FREAK.", 0.5f, 0.5f, 0.3f)),
        )
        assertThat(fields.cardNumber).isEqualTo("176")
        assertThat(fields.cardTotal).isEqualTo("172")
        // O ano do copyright sozinho não vira número.
        val year = CardTextParser.parseFooterRegion(listOf(OcrLine("A4x2 lus.Tomokazo Komiyg 2022 Pokémon/Nintendo", 0.5f, 0.5f, 0.3f)))
        assertThat(year.cardNumber).isNull()
    }
}
