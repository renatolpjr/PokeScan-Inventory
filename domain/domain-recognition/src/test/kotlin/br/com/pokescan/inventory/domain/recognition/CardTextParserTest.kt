package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.OcrLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardTextParserTest {

    @Test
    fun `rodape japones com marca grudada HSV8 e o 1 do numero lido como letra`() {
        // Foto real 20261207_121405 (ナマケロ SV8 117/106 AR).
        val fields = CardTextParser.parse(
            listOf(
                OcrLine("「ナマケロ", 0.40f, 0.06f, 0.04f),
                OcrLine("lus, Mokayo HSV8 D17/106 AR Xのはおあに放す3のR。", 0.40f, 0.95f, 0.015f),
            ),
        )

        assertThat(fields.setCode).isEqualTo("SV8")
        assertThat(fields.cardNumber).isEqualTo("17")
        assertThat(fields.cardTotal).isEqualTo("106")
        assertThat(fields.languageCode).isEqualTo("ja")
        // A letra no lugar do dígito tira a confirmação direta do rodapé.
        assertThat(fields.footerMatched).isFalse()
        assertThat(fields.cardName).isEqualTo("ナマケロ")
    }

    private fun jaFooter(text: String) = CardTextParser.parse(
        listOf(OcrLine("にげる", 0.2f, 0.8f, 0.015f), OcrLine(text, 0.4f, 0.95f, 0.015f)),
    )

    @Test
    fun `rodapes japoneses reais com digitos trocados`() {
        // 05–07/12/2026, Cartas jp: texto exato que o ML Kit leu.
        jaFooter("lvg mf始kudb JM5o92/08) AR TRnカ)=30").let {
            assertThat(it.setCode).isEqualTo("M5")
            assertThat(it.cardNumber).isEqualTo("092")
            assertThat(it.cardTotal).isEqualTo("081")
        }
        jaFooter("3品x2 |カの-30) DIL07B/063 AR 2025").let {
            assertThat(it.cardNumber).isEqualTo("078")
            assertThat(it.cardTotal).isEqualTo("063")
        }
        // Excadrill SV5M 079/071 (07/12): o "5" da sigla lido "S" e o "1" do total lido ")".
        jaFooter("llus, Saboteri H svSM o79/07) AR 2024 Pokémon/Nintendo/Creatures/GAME FREAK").let {
            assertThat(it.setCode).isEqualTo("SV5M")
            assertThat(it.cardNumber).isEqualTo("079")
            assertThat(it.cardTotal).isEqualTo("071")
            assertThat(it.footerMatched).isFalse() // sigla consertada: vai para revisão
        }
        // Rabsca SV2P 079/071 de verdade continua SV2P.
        jaFooter("GSv2P O79/070 AR tの希にいるとむをBれている。 02023 Pokémon/Nintendo/Creatures/GAME FREAK").let {
            assertThat(it.setCode).isEqualTo("SV2P")
            assertThat(it.cardNumber).isEqualTo("079")
        }
        jaFooter("H sw7a 07A/064 AR 62024").let {
            assertThat(it.setCode).isEqualTo("SV7a")
            assertThat(it.cardNumber).isEqualTo("074")
            assertThat(it.cardTotal).isEqualTo("064")
        }
        jaFooter("0svfaの75/06AR 62025").let {
            assertThat(it.cardNumber).isEqualTo("75")
            assertThat(it.cardTotal).isNull() // "06" é o "063" cortado
        }
        jaFooter("こなゆき HSV8 101106 AR 高じぼう").let {
            assertThat(it.setCode).isEqualTo("SV8")
            assertThat(it.cardNumber).isEqualTo("101")
            assertThat(it.cardTotal).isEqualTo("106")
        }
        jaFooter("GSV20o82/070 AR 110").let {
            assertThat(it.setCode).isEqualTo("SV20")
            assertThat(it.cardNumber).isEqualTo("082")
        }
    }

    @Test
    fun `linha do copyright nao vira nome`() {
        assertThat(CardTextParser.cleanName("Pokémon/Nintendo/Creatures/GAME FREAK.")).isNull()
    }

    @Test
    fun `rodape japones limpo confirma`() {
        val fields = CardTextParser.parse(listOf(OcrLine("H SV8a 117/187 AR ポケモン", 0.40f, 0.95f, 0.015f)))

        assertThat(fields.setCode).isEqualTo("SV8a")
        assertThat(fields.cardNumber).isEqualTo("117")
        assertThat(fields.footerMatched).isTrue()
    }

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
    fun `I e l no lugar do 1 e O no lugar do 0 na numeracao`() {
        // "071" com o 1 lido como "l"/"I": antes o total virava "07" (ou o número sumia).
        assertThat(CardTextParser.parseText("H SV2P 012/07l C").cardTotal).isEqualTo("071")
        assertThat(CardTextParser.parseText("012/07I").cardTotal).isEqualTo("071")
        assertThat(CardTextParser.parseText("CRI EN 04l/086").cardNumber).isEqualTo("041")
        assertThat(CardTextParser.parseText("DLR PT 065/1O3").cardTotal).isEqualTo("103")
        assertThat(CardTextParser.parseText("SVI EN 0l2/198").cardNumber).isEqualTo("012")
    }

    @Test
    fun `correcao de digitos nao mexe em siglas nem em prefixos de subcolecao`() {
        assertThat(CardTextParser.fixNumberDigits("TG05/TG30")).isEqualTo("TG05/TG30")
        assertThat(CardTextParser.fixNumberDigits("SVI EN 041/086")).isEqualTo("SVI EN 041/086")
        assertThat(CardTextParser.fixNumberDigits("DLR PI 065/103")).isEqualTo("DLR PI 065/103")
        assertThat(CardTextParser.fixNumberDigits("Pokemon/Nintendo")).isEqualTo("Pokemon/Nintendo")
        val glued = CardTextParser.parseText("CRIEN04l/086")
        assertThat(glued.setCode).isEqualTo("CRI")
        assertThat(glued.cardNumber).isEqualTo("041")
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

    @Test
    fun `faixa do nome recortada le nome e PS mesmo fora do topo da imagem`() {
        // Na ROI do nome as linhas ficam no meio da faixa (centerY ~0.5), fora da regra "topo < 0.14".
        val fields = CardTextParser.parseNameRegion(
            listOf(
                OcrLine("Basic", 0.08f, 0.3f, 0.2f),
                OcrLine("Gourgeist ex", 0.35f, 0.5f, 0.45f),
                OcrLine("HP 310", 0.85f, 0.5f, 0.4f),
            ),
        )
        assertThat(fields.cardName).isEqualTo("Gourgeist ex")
        assertThat(fields.hp).isEqualTo("310")
        assertThat(fields.cardNumber).isNull()
    }

    @Test
    fun `faixa do nome vazia ou so com numeros nao inventa nome`() {
        assertThat(CardTextParser.parseNameRegion(emptyList()).cardName).isNull()
        val digits = CardTextParser.parseNameRegion(listOf(OcrLine("120", 0.4f, 0.5f, 0.4f)))
        assertThat(digits.cardName).isNull()
        assertThat(digits.footerMatched).isFalse()
    }
}
