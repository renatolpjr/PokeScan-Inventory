package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.OcrLine
import br.com.pokescan.inventory.domain.recognition.model.RawPoint
import br.com.pokescan.inventory.domain.recognition.model.SourceGeometry
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FooterRoiPlannerTest {

    private fun rect(left: Double, top: Double, right: Double, bottom: Double) =
        listOf(RawPoint(left, top), RawPoint(right, top), RawPoint(right, bottom), RawPoint(left, bottom))

    private fun source(quad: List<RawPoint>, w: Int = 3060, h: Int = 4080) =
        SourceGeometry("file:///a.jpg", w, h, quad, exifOrientation = 1, rotatedToPortrait = false)

    @Test
    fun `quadrado unitario mapeia os cantos do quadrilatero`() {
        val quad = listOf(RawPoint(100.0, 50.0), RawPoint(900.0, 80.0), RawPoint(950.0, 1200.0), RawPoint(60.0, 1150.0))
        val map = FooterRoiPlanner.squareToQuad(quad)

        listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0).forEachIndexed { i, (u, v) ->
            val p = map(u, v)
            assertThat(p.x).isWithin(1e-6).of(quad[i].x)
            assertThat(p.y).isWithin(1e-6).of(quad[i].y)
        }
    }

    @Test
    fun `retangulo vira transformacao afim`() {
        val map = FooterRoiPlanner.squareToQuad(rect(200.0, 400.0, 1200.0, 1800.0))
        val p = map(0.5, 0.25)
        assertThat(p.x).isWithin(1e-6).of(700.0)
        assertThat(p.y).isWithin(1e-6).of(750.0)
    }

    @Test
    fun `ancora e a linha mais baixa com numeracao`() {
        val lines = listOf(
            OcrLine("HP 60", 0.8f, 0.05f, 0.03f),
            OcrLine("o36/103", 0.35f, 0.95f, 0.02f, 0.12f),
            OcrLine("20/30", 0.5f, 0.70f, 0.02f, 0.06f),
            OcrLine("Illus. Akira Komayama", 0.3f, 0.93f, 0.02f, 0.3f),
        )
        assertThat(FooterRoiPlanner.anchor(lines)?.text).isEqualTo("o36/103")
    }

    @Test
    fun `recorte central da foto de 4080 px usa a resolucao original`() {
        // Carta de 1460×2040 no recorte; a foto original tem o dobro (inSampleSize = 2).
        val quad = rect(70.0, 0.0, 2990.0, 4080.0)
        val number = OcrLine("036/103", 0.33f, 0.86f, 0.0125f, 0.08f) // 25 px de altura no recorte
        val plan = FooterRoiPlanner.plan(listOf(number), 1460, 2040, source(quad))!!

        assertThat(plan.anchored).isTrue()
        // 25 px no recorte = 50 px na foto: decodifica inteira, sem reduzir.
        assertThat(plan.sampleSize).isEqualTo(1)
        assertThat(plan.scale).isEqualTo(1.0)
        // A região envolve a linha e se estende à esquerda (sigla) mais do que à direita.
        val lineLeft = 70 + (0.33 - 0.04) * 2920
        val lineRight = 70 + (0.33 + 0.04) * 2920
        assertThat(plan.left.toDouble()).isLessThan(lineLeft - 100)
        assertThat(plan.right.toDouble()).isGreaterThan(lineRight)
        assertThat(lineLeft - plan.left).isGreaterThan(plan.right - lineRight)
        assertThat(plan.top.toDouble()).isLessThan(0.86 * 4080 - 25)
        assertThat(plan.bottom.toDouble()).isGreaterThan(0.86 * 4080 + 25)
        assertThat(plan.bottom).isAtMost(4080)
    }

    @Test
    fun `letras grandes decodificam reduzidas`() {
        val quad = rect(0.0, 0.0, 6000.0, 8400.0)
        val number = OcrLine("041/086", 0.5f, 0.95f, 0.02f, 0.1f) // 168 px na foto
        val plan = FooterRoiPlanner.plan(listOf(number), 1000, 1400, source(quad, 6000, 8400))!!

        assertThat(plan.sampleSize).isEqualTo(4)
        assertThat(plan.scale).isEqualTo(1.0)
        assertThat(168.0 / plan.sampleSize).isAtLeast(FooterRoiPlanner.TARGET_LINE_PX)
    }

    @Test
    fun `letras pequenas sao ampliadas para 40 px`() {
        val quad = rect(0.0, 0.0, 1000.0, 1400.0)
        val number = OcrLine("041/086", 0.5f, 0.95f, 0.015f, 0.1f) // 21 px na foto
        val plan = FooterRoiPlanner.plan(listOf(number), 1000, 1400, source(quad, 1000, 1400))!!

        assertThat(plan.sampleSize).isEqualTo(1)
        assertThat(21.0 * plan.scale).isWithin(0.5).of(FooterRoiPlanner.TARGET_LINE_PX)
    }

    @Test
    fun `sem numeracao usa a faixa de baixo da carta e passa do pe do recorte`() {
        val quad = rect(500.0, 300.0, 2500.0, 3100.0)
        val plan = FooterRoiPlanner.plan(listOf(OcrLine("Pikachu", 0.4f, 0.06f, 0.04f)), 1000, 1400, source(quad))!!

        assertThat(plan.anchored).isFalse()
        assertThat(plan.left.toDouble()).isWithin(1.0).of(500.0)
        assertThat(plan.right.toDouble()).isWithin(1.0).of(2500.0)
        assertThat(plan.top.toDouble()).isWithin(1.0).of(300 + 0.80 * 2800)
        // Recorte que cortou o pé da carta (retângulo mínimo): a faixa desce 10% além dele.
        assertThat(plan.bottom.toDouble()).isWithin(1.0).of(300 + 1.10 * 2800)
    }

    @Test
    fun `faixa que passaria da foto fica dentro dela`() {
        val quad = rect(0.0, 0.0, 3000.0, 4000.0)
        val plan = FooterRoiPlanner.plan(emptyList(), 1000, 1333, source(quad, 3000, 4000))!!
        assertThat(plan.bottom).isEqualTo(4000)
    }

    @Test
    fun `sem numeracao mas com Illus a faixa comeca nele e desce`() {
        // Oricorio S12a: o OCR só leu "Ax2 lus-Tomokazo Koaiyo にげる" perto do pé do recorte.
        val quad = rect(500.0, 300.0, 2500.0, 3100.0)
        val lines = listOf(OcrLine("Ax2 lus-Tomokazo Koaiyo にげる", 0.5f, 0.97f, 0.02f, 0.8f))
        assertThat(FooterRoiPlanner.illustratorLine(lines)).isNotNull()
        val plan = FooterRoiPlanner.plan(lines, 1000, 1400, source(quad))!!

        assertThat(plan.anchored).isFalse()
        assertThat(plan.top.toDouble()).isWithin(1.0).of(300 + (0.97 - 0.02) * 2800)
        assertThat(plan.bottom.toDouble()).isWithin(2.0).of(300 + (0.97 + 6 * 0.02) * 2800)
        assertThat(FooterRoiPlanner.illustratorLine(listOf(OcrLine("Plus. Power", 0.5f, 0.9f, 0.02f)))).isNull()
    }

    @Test
    fun `numero colado perto do pe tambem vira ancora`() {
        val lines = listOf(OcrLine("M20 207193 AR", 0.3f, 0.95f, 0.02f, 0.3f), OcrLine("120", 0.8f, 0.05f, 0.03f))
        assertThat(FooterRoiPlanner.anchor(lines)?.text).isEqualTo("M20 207193 AR")
        // No meio da carta (dano, texto de ataque) não.
        assertThat(FooterRoiPlanner.anchor(listOf(OcrLine("120130", 0.5f, 0.5f, 0.02f)))).isNull()
    }

    @Test
    fun `quadrilatero invalido nao planeja`() {
        val plan = FooterRoiPlanner.plan(emptyList(), 1000, 1400, source(listOf(RawPoint(0.0, 0.0))))
        assertThat(plan).isNull()
    }

    @Test
    fun `rodape confirmado substitui sigla e numero mas mantem nome`() {
        val primary = OcrFields(setCode = "HV95C", cardNumber = "246", cardTotal = "208", cardName = "Eevee ex", hp = "200")
        val footer = OcrFields(setCode = "CSV95C", cardNumber = "246", cardTotal = "208", languageCode = "zh-tw",
            rarityCode = "SAR", footerMatched = true, cardName = "lixo")

        val merged = primary.mergeFooter(footer)

        assertThat(merged.setCode).isEqualTo("CSV95C")
        assertThat(merged.footerMatched).isTrue()
        assertThat(merged.languageCode).isEqualTo("zh-tw")
        assertThat(merged.rarityCode).isEqualTo("SAR")
        assertThat(merged.cardName).isEqualTo("Eevee ex")
        assertThat(merged.hp).isEqualTo("200")
    }

    @Test
    fun `leitura parcial so preenche o que faltava`() {
        val primary = OcrFields(setCode = "DLR", cardName = "Liepard")
        val footer = OcrFields(setCode = "XXX", cardNumber = "065", cardTotal = "103")

        val merged = primary.mergeFooter(footer)

        assertThat(merged.setCode).isEqualTo("DLR")
        assertThat(merged.cardNumber).isEqualTo("065")
        assertThat(merged.cardTotal).isEqualTo("103")
        assertThat(merged.footerMatched).isFalse()
    }
}
