package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.OcrLine
import br.com.pokescan.inventory.domain.recognition.model.RawPoint
import br.com.pokescan.inventory.domain.recognition.model.SourceGeometry
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Região da foto original (em pixels do arquivo, antes do EXIF) a decodificar para reler o rodapé:
 * decodifica com [sampleSize] e depois redimensiona por [scale] para as letras ficarem com
 * ~[FooterRoiPlanner.TARGET_LINE_PX] px de altura.
 */
data class FooterRoiPlan(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val sampleSize: Int,
    val scale: Double,
    /** A região foi ancorada numa linha com a numeração (senão é a faixa de baixo da carta). */
    val anchored: Boolean,
)

/**
 * Planeja a releitura do rodapé em resolução máxima.
 *
 * O app decodifica a foto reduzida (~1600 px) e o OCR lê a carta inteira: as letras do rodapé ficam
 * com 15–19 px, no limite mínimo do ML Kit (16 px; 24 px recomendado). Aqui a linha da numeração
 * (`036/103`), que o OCR costuma achar mesmo quando erra a sigla, serve de âncora: a região em volta
 * dela (sigla à esquerda, raridade à direita) é recortada da foto original com 40–80 px por linha
 * (reduzida só na decodificação, ampliada se a foto tiver menos). Sem âncora, usa a faixa de baixo da carta.
 */
object FooterRoiPlanner {
    /** Altura alvo da caixa da linha (letras de ~28 px: acima de 24 px o ML Kit não ganha mais). */
    const val TARGET_LINE_PX = 40.0

    /**
     * Faixa do rodapé no recorte quando não há âncora. Passa do pé do recorte: com o retângulo
     * mínimo (capinha, dedos) o recorte costuma cortar a linha do código, logo abaixo de "Illus.".
     */
    const val FOOTER_BAND_START = 0.80
    const val FOOTER_BAND_END = 1.10
    private const val LOW_LINE = 0.75f

    /** Altura típica da caixa de uma linha do rodapé em relação à altura da carta. */
    const val FOOTER_LINE_RATIO = 0.021

    /** Limite de pixels da região já redimensionada (memória e tempo do OCR). */
    const val MAX_OUTPUT_PIXELS = 4_000_000.0

    private val ILLUS = Regex("(?i)(?<![a-z])[il1|]{0,2}lus[.,:\\-]")

    /** Faixa abaixo do "Illus.": a linha do código vem logo depois (até ~5 linhas, com folga). */
    private const val ILLUS_BAND_LINES = 6

    private val NUMBER = Regex("(?<![A-Za-z0-9])[A-Z]{0,2}\\d{1,3}\\s*[/|]\\s*[A-Z]{0,2}\\d{2,3}(?!\\d)")

    /** Linha mais baixa da carta que tem uma numeração `NNN/TTT` (ou `NNNTTT` colado, perto do pé). */
    fun anchor(lines: List<OcrLine>): OcrLine? =
        lines.filter { line ->
            var text = CardTextParser.fixNumberDigits(line.text)
            if (line.centerY >= LOW_LINE) text = CardTextParser.fixGluedNumber(text)
            NUMBER.containsMatchIn(text) && line.height > 0f
        }.maxByOrNull { it.centerY }

    /** Linha "Illus. Fulano" (ou lida torta: "lus-", "llus") na metade de baixo da carta. */
    fun illustratorLine(lines: List<OcrLine>): OcrLine? =
        lines.filter { it.centerY >= 0.5f && it.height > 0f && ILLUS.containsMatchIn(it.text) }.maxByOrNull { it.centerY }

    fun plan(lines: List<OcrLine>, cropWidth: Int, cropHeight: Int, source: SourceGeometry): FooterRoiPlan? {
        if (cropWidth <= 0 || cropHeight <= 0 || source.quad.size != 4) return null
        val w = cropWidth.toDouble()
        val h = cropHeight.toDouble()
        val toRaw = squareToQuad(source.quad)
        // Até 15% além das bordas do recorte (a homografia extrapola): o recorte pode ter cortado o pé.
        fun raw(x: Double, y: Double): RawPoint = toRaw((x / w).coerceIn(-MARGIN, 1 + MARGIN), (y / h).coerceIn(-MARGIN, 1 + MARGIN))

        val anchorLine = anchor(lines)
        val left: Double
        val right: Double
        val top: Double
        val bottom: Double
        val lineCenterX: Double
        val lineCenterY: Double
        val lineHeight: Double
        if (anchorLine != null) {
            lineCenterX = anchorLine.centerX * w
            lineCenterY = anchorLine.centerY * h
            lineHeight = max(anchorLine.height * h, 1.0)
            val lineWidth = if (anchorLine.width > 0f) anchorLine.width * w else 4 * lineHeight
            // Sigla da coleção (e marca de regulamentação) à esquerda; raridade e "20/30" à direita.
            left = lineCenterX - lineWidth / 2 - min(max(2.0 * lineWidth, 6 * lineHeight), 0.6 * w)
            right = lineCenterX + lineWidth / 2 + max(0.5 * lineWidth, 3 * lineHeight)
            top = lineCenterY - 1.5 * lineHeight
            bottom = lineCenterY + 1.5 * lineHeight
        } else if (illustratorLine(lines) != null) {
            // Sem numeração, mas com "Illus. Fulano": a linha do código fica logo abaixo dela (caso
            // real: Oricorio S12a, recorte pelo retângulo mínimo cortou o pé da carta).
            val illus = illustratorLine(lines)!!
            lineHeight = max(illus.height * h, FOOTER_LINE_RATIO * h * 0.5)
            lineCenterX = w / 2
            lineCenterY = illus.centerY * h + 2 * lineHeight
            left = 0.0
            right = w
            top = illus.centerY * h - lineHeight
            bottom = illus.centerY * h + ILLUS_BAND_LINES * lineHeight
        } else {
            lineHeight = FOOTER_LINE_RATIO * h
            lineCenterX = w / 2
            lineCenterY = (FOOTER_BAND_START + 1) / 2 * h
            left = 0.0
            right = w
            top = FOOTER_BAND_START * h
            bottom = FOOTER_BAND_END * h
        }

        val corners = listOf(raw(left, top), raw(right, top), raw(right, bottom), raw(left, bottom))
        val rawLeft = corners.minOf { it.x }.toInt().coerceIn(0, source.rawWidth)
        val rawRight = kotlin.math.ceil(corners.maxOf { it.x }).toInt().coerceIn(0, source.rawWidth)
        val rawTop = corners.minOf { it.y }.toInt().coerceIn(0, source.rawHeight)
        val rawBottom = kotlin.math.ceil(corners.maxOf { it.y }).toInt().coerceIn(0, source.rawHeight)
        if (rawRight - rawLeft < MIN_SIDE || rawBottom - rawTop < MIN_SIDE) return null

        val lineTop = raw(lineCenterX, lineCenterY - lineHeight / 2)
        val lineBottom = raw(lineCenterX, lineCenterY + lineHeight / 2)
        val rawLineHeight = hypot(lineBottom.x - lineTop.x, lineBottom.y - lineTop.y)
        if (rawLineHeight < 1.0) return null

        // Reduz só em potências de 2 (decodificação), mantendo a linha entre 40 e 80 px; amplia
        // quando a foto tem menos que isso. Nunca reduz por interpolação: perde detalhe das letras.
        var sample = 1
        while (rawLineHeight / (sample * 2) >= TARGET_LINE_PX) sample *= 2
        var scale = (TARGET_LINE_PX / (rawLineHeight / sample)).coerceIn(1.0, MAX_SCALE)
        val outPixels = (rawRight - rawLeft) / sample.toDouble() * scale * ((rawBottom - rawTop) / sample.toDouble() * scale)
        if (outPixels > MAX_OUTPUT_PIXELS) scale *= kotlin.math.sqrt(MAX_OUTPUT_PIXELS / outPixels)

        return FooterRoiPlan(rawLeft, rawTop, rawRight, rawBottom, sample, scale, anchored = anchorLine != null)
    }

    /**
     * Transformação projetiva do quadrado unitário para o quadrilátero (Heckbert, 1989):
     * (0,0)→quad[0], (1,0)→quad[1], (1,1)→quad[2], (0,1)→quad[3].
     */
    fun squareToQuad(quad: List<RawPoint>): (Double, Double) -> RawPoint {
        require(quad.size == 4) { "São esperados 4 cantos" }
        val (x0, y0) = quad[0].x to quad[0].y
        val (x1, y1) = quad[1].x to quad[1].y
        val (x2, y2) = quad[2].x to quad[2].y
        val (x3, y3) = quad[3].x to quad[3].y
        val sx = x0 - x1 + x2 - x3
        val sy = y0 - y1 + y2 - y3
        val a: Double
        val b: Double
        val d: Double
        val e: Double
        val g: Double
        val hh: Double
        if (kotlin.math.abs(sx) < EPSILON && kotlin.math.abs(sy) < EPSILON) {
            a = x1 - x0; b = x3 - x0; d = y1 - y0; e = y3 - y0; g = 0.0; hh = 0.0
        } else {
            val dx1 = x1 - x2
            val dx2 = x3 - x2
            val dy1 = y1 - y2
            val dy2 = y3 - y2
            val den = dx1 * dy2 - dx2 * dy1
            g = if (den == 0.0) 0.0 else (sx * dy2 - dx2 * sy) / den
            hh = if (den == 0.0) 0.0 else (dx1 * sy - sx * dy1) / den
            a = x1 - x0 + g * x1; b = x3 - x0 + hh * x3
            d = y1 - y0 + g * y1; e = y3 - y0 + hh * y3
        }
        return { u, v ->
            val z = g * u + hh * v + 1.0
            RawPoint((a * u + b * v + x0) / z, (d * u + e * v + y0) / z)
        }
    }

    private const val EPSILON = 1e-9
    private const val MARGIN = 0.15
    private const val MIN_SIDE = 8
    private const val MAX_SCALE = 4.0
}

/**
 * Junta a leitura do rodapé em alta resolução à leitura da carta inteira: rodapé confirmado
 * substitui sigla, número, total, idioma e raridade; leitura parcial só preenche o que faltava.
 * Nome, PS/HP e escrita continuam os da carta inteira.
 */
fun OcrFields.mergeFooter(footer: OcrFields): OcrFields = if (footer.footerMatched) {
    copy(
        setCode = footer.setCode,
        cardNumber = footer.cardNumber,
        cardTotal = footer.cardTotal,
        languageCode = footer.languageCode ?: languageCode,
        regulationMark = footer.regulationMark ?: regulationMark,
        rarityCode = footer.rarityCode ?: rarityCode,
        footerMatched = true,
        footerText = footer.footerText ?: footerText,
    )
} else {
    val takeNumber = cardNumber == null && footer.cardNumber != null
    copy(
        setCode = setCode ?: footer.setCode,
        cardNumber = if (takeNumber) footer.cardNumber else cardNumber,
        cardTotal = if (takeNumber) footer.cardTotal else cardTotal,
        languageCode = languageCode ?: footer.languageCode,
        rarityCode = rarityCode ?: footer.rarityCode,
    )
}
