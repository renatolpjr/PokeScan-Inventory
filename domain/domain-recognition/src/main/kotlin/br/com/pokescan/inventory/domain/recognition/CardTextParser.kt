package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.OcrLine

/**
 * Extrai os campos de uma carta a partir das linhas do OCR e da posição delas (ROIs).
 *
 * Ordem de decisão — rodapé primeiro:
 * 1. **Rodapé** (`y > 0.84`): `CÓDIGO(3) [IDIOMA(2)] [REGULAÇÃO] NNN/NNN` (Escarlate e Violeta em
 *    diante). Tolerante a texto grudado (`CRIEN041/086`) e a trocas comuns do OCR (`PT`→`PI`).
 *    Promos: `SVP EN 085`, `SWSH051`. Eras antigas: só `NNN/NNN` ou `TG05/TG30`.
 * 2. **Topo** (`y < 0.14`): nome = maior texto da faixa do nome, sem rótulos de estágio;
 *    PS/HP = número de 2–3 dígitos no canto superior direito.
 * 3. Sem posições úteis, cai para regex no texto corrido.
 */
object CardTextParser {

    fun parse(lines: List<OcrLine>): OcrFields {
        val fullText = lines.joinToString(" ") { it.text }
        val bottomText = lines.filter { it.centerY >= FOOTER_START }.joinToString(" ") { it.text }

        var fields = OcrFields()
        for (text in listOf(bottomText, fullText)) {
            fields = parseFooter(text) ?: continue
            break
        }
        if (fields.cardNumber == null) {
            for (text in listOf(bottomText, fullText)) {
                val match = NUMBER_ONLY.find(text) ?: continue
                fields = fields.copy(cardNumber = match.groupValues[1], cardTotal = match.groupValues[2])
                break
            }
        }

        val top = lines.filter { it.centerY <= TOP_END }.sortedByDescending { it.height }
        val hp = top.firstNotNullOfOrNull { line ->
            if (line.centerX < 0.55f) return@firstNotNullOfOrNull null
            HP_VALUE.find(line.text.replace(" ", ""))?.groupValues?.get(1)
        } ?: HP_IN_TEXT.find(fullText)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }

        val name = top.firstNotNullOfOrNull { line ->
            if (line.centerX !in 0.12f..0.78f) return@firstNotNullOfOrNull null
            cleanName(line.text)
        } ?: NAME_BEFORE_HP.find(fullText)?.groupValues?.get(1)?.let(::cleanName)

        return fields.copy(cardName = name, hp = hp)
    }

    /** Versão sem posições (texto corrido), para quando o OCR não devolve linhas. */
    fun parseText(text: String): OcrFields =
        parse(text.lines().filter { it.isNotBlank() }.map { OcrLine(it, 0.5f, 0.5f, 0f) })

    internal fun parseFooter(text: String): OcrFields? {
        FOOTER_SV.find(text)?.let { m ->
            val (code, lang, regulation, number, total) = m.destructured
            return OcrFields(
                setCode = code,
                cardNumber = number,
                cardTotal = total,
                languageCode = FOOTER_LANGUAGES[lang],
                regulationMark = regulation.ifEmpty { null },
                footerMatched = true,
            )
        }
        FOOTER_PROMO.find(text)?.let { m ->
            val (code, lang, number) = m.destructured
            return OcrFields(
                setCode = code,
                cardNumber = number,
                languageCode = FOOTER_LANGUAGES[lang],
                footerMatched = true,
            )
        }
        return null
    }

    internal fun cleanName(raw: String): String? {
        var name = raw.trim()
        repeat(3) { name = STAGE_PREFIX.replace(name, "").trim(' ', '-', ':') }
        name = name.replace(LEADING_DIGITS, "").replace(HP_LABEL, "").replace(TRAILING_HP, "").trim()
        return name.takeIf { it.length >= 3 && !it.all { c -> c.isDigit() || c.isWhitespace() } }
    }

    private const val FOOTER_START = 0.84f
    private const val TOP_END = 0.14f

    /** `CRI EN 041/086`, `CRIEN041/086`, `SVI EN G 012/198`, `DLR PI 065/103`, `TWM EN 167/167`. */
    private val FOOTER_SV = Regex(
        "(?<![A-Za-z0-9])([A-Z]{3})\\s*([A-Z][A-Z1])?\\s*([A-Z])?\\s*([A-Z]{0,2}\\d{1,3})\\s*[/|]\\s*([A-Z]{0,2}\\d{2,3})(?!\\d)",
    )

    /** Promos: `SVP EN 085`, `SWSH051`, `SM210`. */
    private val FOOTER_PROMO = Regex(
        "(?<![A-Za-z0-9])(SVP|SWSH|SMP|SM|XY|BW|HGSS|DP|MEP)\\s*([A-Z]{2})?\\s*(\\d{2,3})(?![\\d/])",
    )

    /** Eras sem sigla: `125/198`, `TG05/TG30`, `GG12/GG70`. */
    private val NUMBER_ONLY = Regex("(?<![A-Za-z0-9])([A-Z]{0,2}\\d{1,3})\\s*[/|]\\s*([A-Z]{0,2}\\d{2,3})(?!\\d)")

    /** Sigla de idioma impressa no rodapé → código do catálogo da TCGdex (com trocas comuns do OCR). */
    private val FOOTER_LANGUAGES = mapOf(
        "EN" to "en", "PT" to "pt", "PI" to "pt", "P1" to "pt",
        "ES" to "es", "FR" to "fr", "DE" to "de", "IT" to "it",
    )

    private val STAGE_PREFIX = Regex(
        "^(?:B[AÁ]SICO|BASIC|EST[AÁ]GIO\\s*\\d?|STAGE\\s*\\d?|EVOLUI\\s+DE.*|EVOLVES\\s+FROM.*|TREINADOR|TRAINER|" +
            "ENERGIA|ENERGY|ITEM|APOIADOR|SUPPORTER|EST[AÁ]DIO|STADIUM|基本|基礎|たね|[12]\\s*進化|[12]\\s*階進化)\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val LEADING_DIGITS = Regex("^\\d+\\s*")
    private val HP_LABEL = Regex("\\b(?:HP|PS)\\b", RegexOption.IGNORE_CASE)
    private val TRAILING_HP = Regex("\\s+\\d{2,3}$")
    private val HP_VALUE = Regex("^\\D{0,3}(\\d{2,3})\\D{0,3}$")
    private val HP_IN_TEXT = Regex("\\b(?:HP|PS)\\s*(\\d{2,3})\\b|\\b(\\d{2,3})\\s*(?:HP|PS)\\b", RegexOption.IGNORE_CASE)
    private val NAME_BEFORE_HP = Regex(
        "([A-Za-zÀ-ÿ0-9'\\- \\u3040-\\u30ff\\u3400-\\u9fff]{2,40}?)\\s*(?:(?:HP|PS)\\s*\\d{2,3}|\\d{2,3}\\s*(?:HP|PS))\\b",
        RegexOption.IGNORE_CASE,
    )
}
