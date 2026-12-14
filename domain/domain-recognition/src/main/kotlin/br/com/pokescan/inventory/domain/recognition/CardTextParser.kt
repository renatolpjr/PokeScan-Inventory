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

        // "o36/103" → "036/103": o OCR troca zero por "o" no número. Na faixa do rodapé também
        // "207193" → "207/193" (barra apagada pelo reflexo ou pelas letras pequenas).
        val footerSources = listOf(fixGluedNumber(fixNumberDigits(bottomText)), fixNumberDigits(fullText))
        // Carta japonesa (kana em qualquer parte): o rodapé pode não ter kana nenhum.
        val japanese = KANA.containsMatchIn(fullText) && !isMostlyChinese(fullText)
        var fields = OcrFields()
        for (text in footerSources) {
            fields = parseFooter(text, japanese) ?: continue
            break
        }
        if (fields.cardNumber == null) {
            for (text in footerSources) {
                val match = NUMBER_ONLY.find(text) ?: continue
                val (number, total) = numberAndTotal(match.groupValues[1], match.groupValues[2])
                fields = fields.copy(cardNumber = number, cardTotal = total)
                break
            }
        }
        fields = dropTruncatedTotal(fields)
        // Raridade impressa logo depois da numeração ("246/208 SAR").
        if (fields.cardNumber != null) {
            fields = fields.copy(rarityCode = footerSources.firstNotNullOfOrNull(::printedRarity))
        }
        // Recorte que falhou (crop central) não põe o rodapé na faixa de baixo: guarda o fim do texto.
        val footerText = bottomText.trim().ifEmpty { fullText.trim().takeLast(MAX_FOOTER_TEXT) }
        fields = fields.copy(footerText = footerText.take(MAX_FOOTER_TEXT).ifEmpty { null })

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

    /**
     * Leitura de uma faixa recortada do rodapé (releitura em alta resolução): todas as linhas são
     * do rodapé, qualquer que seja a posição delas na faixa.
     */
    fun parseFooterRegion(lines: List<OcrLine>): OcrFields {
        val fields = parse(lines.map { it.copy(centerY = 1f) })
        if (fields.cardNumber != null) return fields
        // Só aqui (a faixa é o rodapé): número grudado no que sobrou da sigla. Caso real, Oricorio
        // S12a 176/172 lido "2aEL176172 AR" na variante binarizada.
        val text = fixGluedNumber(fixNumberDigits(lines.joinToString(" ") { it.text }))
        val match = LOOSE_FOOTER_NUMBER.findAll(text).firstOrNull { m ->
            val number = m.groupValues[1].toInt()
            val total = m.groupValues[2].toInt()
            total >= MIN_PRINTED_TOTAL && number in 1..(total * 3)
        } ?: return fields
        val number = match.groupValues[1]
        return fields.copy(
            cardNumber = number,
            cardTotal = match.groupValues[2],
            rarityCode = fields.rarityCode ?: printedRarity(text),
        )
    }

    /**
     * Leitura da faixa do nome recortada do topo da carta (ROI ampliada): todas as linhas são do
     * topo; as posições horizontais continuam valendo (nome à esquerda/centro, PS/HP à direita).
     * Devolve só nome e PS/HP: numa faixa do topo não há rodapé.
     */
    fun parseNameRegion(lines: List<OcrLine>): OcrFields {
        if (lines.isEmpty()) return OcrFields()
        val fields = parse(lines.map { it.copy(centerY = NAME_REGION_Y) })
        return OcrFields(cardName = fields.cardName, hp = fields.hp)
    }

    /** Versão sem posições (texto corrido), para quando o OCR não devolve linhas. */
    fun parseText(text: String): OcrFields =
        parse(text.lines().filter { it.isNotBlank() }.map { OcrLine(it, 0.5f, 0.5f, 0f) })

    internal fun parseFooter(text: String, japanese: Boolean = KANA.containsMatchIn(text)): OcrFields? {
        if (japanese) parseJapaneseFooter(text)?.let { return it }
        FOOTER_SV.find(text)?.let { m ->
            val (code, lang, regulation, number, total) = m.destructured
            // Carta japonesa não tem "CRI EN": sem idioma, 3 letras antes do número são sujeira do
            // OCR ("DIL 078/063") e não podem confirmar uma coleção.
            if (japanese && lang.isEmpty()) return@let
            return OcrFields(
                setCode = code,
                cardNumber = number,
                cardTotal = total,
                languageCode = FOOTER_LANGUAGES[lang],
                regulationMark = regulation.ifEmpty { null },
                footerMatched = true,
            )
        }
        FOOTER_CN.find(text)?.let { m ->
            val (mark, number, total) = m.destructured
            return OcrFields(
                setCode = mark.uppercase().replace(WHITESPACE, ""),
                cardNumber = number,
                cardTotal = total,
                languageCode = CHINESE_CATALOG,
                footerMatched = true,
            )
        }
        // Texto chinês com a marca da coleção ilegível ("J301C", "J30h C", "HV95C"): guarda a marca
        // como sigla aproximada (o catálogo casa por semelhança) sem dar o rodapé como confirmado.
        if (isMostlyChinese(text)) {
            FOOTER_CN_LOOSE.find(text)?.let { m ->
                val (mark, number, total) = m.destructured
                return OcrFields(
                    setCode = (mark + "C").uppercase().replace(WHITESPACE, ""),
                    cardNumber = number,
                    cardTotal = total,
                    languageCode = CHINESE_CATALOG,
                    footerMatched = false,
                )
            }
        }
        // Japonês (e chinês tradicional da TCGdex): sigla da coleção com dígitos, sem idioma —
        // `SV6 108/101`, `M2a 207/193`, `S12a 176/172`, `sv9a 067/063`, muitas vezes com a marca de
        // regulamentação grudada (`HSV6108/101`). A sigla é casada por semelhança com o id da coleção.
        FOOTER_ASIAN.find(text)?.let { m ->
            val (code, number, total) = m.destructured
            return OcrFields(
                setCode = code.uppercase(),
                cardNumber = number,
                cardTotal = total,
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

    /**
     * Japonês: marca de regulação + sigla da coleção (= id da TCGdex) antes do número, sem
     * idioma — `H SV8 117/106 AR`, com a marca às vezes grudada (`HSV8`).
     */
    private fun parseJapaneseFooter(text: String): OcrFields? {
        FOOTER_JA.find(text)?.let { m ->
            val (code, rawNumber, total) = m.destructured
            val (number, _) = numberAndTotal(rawNumber, total)
            return OcrFields(
                setCode = japaneseSetCode(code),
                cardNumber = number,
                cardTotal = total,
                languageCode = JAPANESE_CATALOG,
                // Letra no lugar de um dígito do número ("D17" de "117") ou da sigla ("svSM"): não confirma.
                footerMatched = number == rawNumber && !setCodeHadLetterDigit(code),
            )
        }
        // Barra perdida pelo OCR: "HSV8 101106", "GSV3112108" (= 112/108).
        FOOTER_JA_NO_SLASH.find(text)?.let { m ->
            val (code, number, total) = m.destructured
            return OcrFields(
                setCode = japaneseSetCode(code),
                cardNumber = number,
                cardTotal = total,
                languageCode = JAPANESE_CATALOG,
                footerMatched = false,
            )
        }
        return null
    }

    /**
     * Texto de carta chinesa: ideogramas e quase nenhum kana. O OCR inventa um kana aqui e ali
     * (o ícone do Pikachu virou "ゾ"), por isso a proporção e não a ausência.
     */
    internal fun isMostlyChinese(text: String): Boolean {
        val han = HAN.findAll(text).count()
        val kana = KANA.findAll(text).count()
        return han >= MIN_HAN && han > kana * 3
    }

    /**
     * Letras que o OCR põe no lugar de dígitos da numeração: zero lido como "o"/"O" no começo do
     * número (`o36/103`, `O12/198`) e, dentro do número ou do total, "I"/"l" no lugar do "1" e
     * "O"/"o" no lugar do "0" (`012/07l` → `012/071`, `04l/086` → `041/086`). Só mexe em
     * trechos com dígito colados à barra; prefixos de subcoleção (`TG05/TG30`) ficam como estão.
     */
    internal fun fixNumberDigits(text: String): String {
        // Rodapés japoneses (fotos reais de 05–07/12/2026): "JM5o92/08)" = "J M5 092/081",
        // "DIL07B/063" = "…073/063" (o nome desempata o último dígito), "sw7a 07A/064" = "074/064".
        val glued = OCR_GLUED_ZERO.replace(text, " 0")
            .let { t -> OCR_LETTER_DIGIT.replace(t) { m -> m.groupValues[1] + (LETTER_AS_DIGIT[m.groupValues[2][0]] ?: m.groupValues[2]) } }
            .let { t -> OCR_GLUED_NUMBER.replace(t, " ") }
            .let { t -> OCR_TOTAL_PAREN.replace(t) { m -> m.groupValues[1] + "1" } }
        val zeroFixed = OCR_ZERO.replace(glued, "0")
        val totalFixed = OCR_TOTAL.replace(zeroFixed) { m -> m.groupValues[1] + digitsOnly(m.groupValues[2]) }
        val numberFixed = OCR_NUMBER.replace(totalFixed) { m -> digitsOnly(m.groupValues[1]) + m.groupValues[2] }
        // Barra lida como "1"/"l"/"I" entre dois números de 3 dígitos: `2461208` → `246/208`.
        return SLASH_AS_ONE.replace(numberFixed, "$1/$2")
    }

    private fun digitsOnly(token: String): String {
        if (token.none { it.isDigit() }) return token
        return token.map { c ->
            when (c) {
                'O', 'o' -> '0'
                'I', 'l' -> '1'
                else -> c
            }
        }.joinToString("")
    }

    internal fun cleanName(raw: String): String? {
        // Bordas da caixa do nome lidas como colchetes ("「ナマケロ") atrapalham a busca por nome.
        var name = raw.trim().trim(*NAME_BRACKETS)
        repeat(3) { name = STAGE_PREFIX.replace(name, "").trim(' ', '-', ':') }
        name = name.replace(LEADING_DIGITS, "").replace(HP_LABEL, "").replace(TRAILING_HP, "").trim()
        // Linha do copyright ("©2023 Pokémon/Nintendo/Creatures/GAME FREAK.") não é nome.
        if (COPYRIGHT.containsMatchIn(name)) return null
        return name.takeIf { it.length >= 3 && !it.all { c -> c.isDigit() || c.isWhitespace() } }
    }

    /**
     * "sw7a" → "SV7a", "sv8" → "SV8", "m5" → "M5": a letra final fica como lida (SV8a × SV4K).
     * Depois de "SV", o dígito lido como letra parecida volta a ser dígito: "svSM" → "SV5M".
     */
    private fun japaneseSetCode(raw: String): String {
        val upper = raw.uppercase()
        val prefix = when {
            upper.startsWith("SV") || upper.startsWith("SW") -> "SV"
            upper.startsWith("SM") -> "SM"
            upper.startsWith("S") -> "S"
            else -> "M"
        }
        val rest = raw.drop(prefix.length)
        val fixedRest = if (prefix == "SV" && rest.isNotEmpty() && !rest[0].isDigit()) {
            (SET_CODE_LETTER_AS_DIGIT[rest[0]] ?: rest[0].toString()) + rest.drop(1)
        } else {
            rest
        }
        return prefix + fixedRest
    }

    /** A sigla veio com um dígito lido como letra ("svSM"): a coleção é palpite, não confirma sozinha. */
    private fun setCodeHadLetterDigit(raw: String): Boolean =
        raw.length > 2 && raw.substring(0, 2).uppercase().let { it == "SV" || it == "SW" } && !raw[2].isDigit()

    /**
     * Total de 2 dígitos começando por zero ("75/06AR" de "075/063") foi cortado pelo OCR: não
     * existe total impresso assim. Melhor sem total do que com um errado.
     */
    private fun dropTruncatedTotal(fields: OcrFields): OcrFields {
        val total = fields.cardTotal ?: return fields
        return if (total.length == 2 && total[0] == '0') fields.copy(cardTotal = null) else fields
    }

    private const val FOOTER_START = 0.84f
    private const val TOP_END = 0.14f
    private const val NAME_REGION_Y = 0.06f

    /** `CRI EN 041/086`, `CRIEN041/086`, `SVI EN G 012/198`, `DLR PI 065/103`, `TWM EN 167/167`. */
    private val FOOTER_SV = Regex(
        "(?<![A-Za-z0-9])([A-Z]{3})\\s*([A-Z][A-Z1])?\\s*([A-Z])?\\s*([A-Z]{0,2}\\d{1,3})\\s*[/|]\\s*([A-Z]{0,2}\\d{2,3})(?!\\d)",
    )

    /**
     * Chinês simplificado (China continental): marca da coleção numa caixa antes do número, sem
     * idioma — `30th C 036/103`, `csv9.5 C 246/208`, `CS4aC 012/184`, `CBB4C 001/192`. A caixa
     * termina em "C" e o OCR às vezes separa ou gruda esse "C" no número (`30th C036/103`).
     */
    private val FOOTER_CN = Regex(
        "(?<![A-Za-z0-9])((?:\\d{2}\\s?th|CSV\\s?\\d[\\d.]*[A-Za-z]?|CS\\s?\\d[\\d.]*[A-Za-z]?|CBB\\s?\\d+|151)\\s?C)" +
            "\\s*(\\d{1,3})\\s*[/|]\\s*(\\d{2,3})(?!\\d)",
        RegexOption.IGNORE_CASE,
    )

    /** Marca qualquer (2–7 caracteres) + "C" antes de NNN/NNN; só para texto chinês. */
    private val FOOTER_CN_LOOSE = Regex(
        "(?<![A-Za-z0-9.])([A-Za-z0-9][A-Za-z0-9.]{1,6}?)\\s?C\\s*(\\d{1,3})\\s*[/|]\\s*(\\d{2,3})(?!\\d)",
        RegexOption.IGNORE_CASE,
    )
    private val HAN = Regex("\\p{IsHan}")
    private const val MIN_HAN = 4
    private val KANA = Regex("[\\p{IsHiragana}\\p{IsKatakana}]")
    private val OCR_ZERO = Regex("(?<![A-Za-z0-9])[oO](?=\\d{1,2}\\s*[/|]\\s*\\d)")

    /** Número e total de 3 dígitos colados, sem barra (`207193`), só na faixa do rodapé. */
    internal fun fixGluedNumber(text: String): String =
        if (NUMBER_ONLY.containsMatchIn(text)) text else GLUED_NUMBER.replace(text, "$1/$2")

    /** `NNN/NNN` com qualquer coisa antes (letra grudada), só para a releitura da faixa do rodapé. */
    private val LOOSE_FOOTER_NUMBER = Regex("(?<![0-9])(\\d{3})\\s*[/|]\\s*(\\d{3})(?!\\d)")
    private const val MIN_PRINTED_TOTAL = 20

    private val GLUED_NUMBER = Regex("(?<![0-9/.,])(\\d{3})(\\d{3})(?![0-9/.,])")

    /**
     * Sigla asiática (letras + 1–2 dígitos + letra opcional) antes de `NNN/NNN`. A letra final nunca é
     * "C": `30th C`/`CSV9.5C` são do chinês simplificado e `XY1C` em texto latino é lixo do OCR.
     */
    private val FOOTER_ASIAN = Regex(
        "(?<![A-Za-z0-9])([A-Za-z]{1,4}\\d{1,2}[A-BD-Za-bd-z]?)\\s*(\\d{3})\\s*[/|]\\s*(\\d{3})(?!\\d)",
    )

    /** Exatamente 3 dígitos + "1"/"l"/"I" + 3 dígitos, sem outros dígitos ou barra em volta. */
    private val SLASH_AS_ONE = Regex("(?<![0-9/])(\\d{3})[1lI](\\d{3})(?![0-9/])")
    /** Total depois da barra com "I"/"l"/"O" entre os dígitos: `/07l`, `/O71`, `/1O3`. */
    private val OCR_TOTAL = Regex("(/\\s*)([0-9OoIl]{2,3})(?![A-Za-z0-9])")

    /** Número antes da barra começando por dígito, com "I"/"l"/"O" no meio ou no fim: `04l/`, `1O/`. */
    private val OCR_NUMBER = Regex("(?<![0-9])([0-9][0-9OoIl]{0,2})(\\s*/)")

    /**
     * Rodapé japonês: `[REG] SIGLA NNN/TTT` com sigla no formato da TCGdex `ja` (`SV8`, `SV8a`,
     * `SV4K`, `S12a`, `SM12a`). O número pode trazer uma letra no lugar do primeiro dígito (`D17`).
     */
    private val FOOTER_JA = Regex(
        "(?<![A-Za-z0-9])(?:[A-Z]\\s*)?($JA_SET_CODE)\\s+([A-Z]?\\d{1,3})\\s*[/|]\\s*(\\d{2,3})(?!\\d)",
    )
    private val FOOTER_JA_NO_SLASH = Regex(
        "(?<![A-Za-z0-9])(?:[A-Z]\\s*)?($JA_SET_CODE)\\s*(\\d{3})(\\d{3})(?![\\d/])",
    )

    /** "0" lido "o" grudado no fim da sigla: "M5o92/" → "M5 092/". */
    private val OCR_GLUED_ZERO = Regex("(?<=\\d)[oO](?=\\d{2}\\s*[/|]\\s*\\d)")

    /** Último dígito do número lido como letra parecida: "07A/" → "074/", "07B/" → "078/". */
    private val OCR_LETTER_DIGIT = Regex("(?<![0-9])(\\d{2})([ABSZG])(?=\\s*[/|]\\s*\\d)")
    private val LETTER_AS_DIGIT = mapOf('A' to "4", 'B' to "8", 'S' to "5", 'Z' to "2", 'G' to "6")

    /** Número de 3 dígitos grudado em letras: "DIL078/063" → "DIL 078/063". */
    private val OCR_GLUED_NUMBER = Regex("(?<=[A-Za-z])(?=\\d{3}\\s*[/|]\\s*\\d)")

    /** "1" final do total lido como parêntese: "/08)" → "/081". */
    private val OCR_TOTAL_PAREN = Regex("(/\\s*\\d{2})[)\\]](?![0-9A-Za-z])")

    private val COPYRIGHT = Regex("Pok[eé]mon\\s*/|Nintendo|GAME\\s*FREAK|Creatures", RegexOption.IGNORE_CASE)
    private const val JAPANESE_CATALOG = "ja"

    /** Siglas japonesas (`SV8`, `SV8a`, `S12a`, `SM12a`, `M1L`, `M5`), com sv/sw minúsculos do OCR. */
    private const val JA_SET_CODE =
        "(?:[Ss][VvWw](?:\\d|[SOIlZB](?=\\d|[A-Za-z]?\\s))\\d?[a-zA-Z]?|(?:[Ss][Mm]|[Ss]|M)\\d{1,2}[a-zA-Z]?)"

    /** Dígito da sigla lido como letra ("svSM" = SV5M). */
    private val SET_CODE_LETTER_AS_DIGIT = mapOf('S' to "5", 'O' to "0", 'I' to "1", 'l' to "1", 'Z' to "2", 'B' to "8")

    /** Catálogo do app que recebe as coleções chinesas (TCGdex `zh-tw` e PokéWallet `chn`). */
    private const val CHINESE_CATALOG = "zh-tw"
    private val WHITESPACE = Regex("\\s+")
    private const val MAX_FOOTER_TEXT = 160

    /**
     * Letra solta grudada no número com total só de dígitos (`C036/103`, resto da marca "30th C")
     * não faz parte do número; prefixos de 2 letras ou com total também com letras (`TG05/TG30`,
     * `GG12/GG70`) são números de subcoleção e ficam.
     */
    internal fun numberAndTotal(number: String, total: String): Pair<String, String> {
        val strayLetter = number.length >= 2 && number[0].isLetter() && number.drop(1).all { it.isDigit() } &&
            total.all { it.isDigit() }
        return (if (strayLetter) number.drop(1) else number) to total
    }

    /** Promos: `SVP EN 085`, `SWSH051`, `SM210`. */
    private val FOOTER_PROMO = Regex(
        "(?<![A-Za-z0-9])(SVP|SWSH|SMP|SM|XY|BW|HGSS|DP|MEP)\\s*([A-Z]{2})?\\s*(\\d{2,3})(?![\\d/])",
    )

    /** Eras sem sigla: `125/198`, `TG05/TG30`, `GG12/GG70`. */
    /**
     * Sigla de raridade impressa depois de "NNN/TTT" (cartas asiáticas e SV): "246/208 SAR",
     * "036/103 C". Só as siglas conhecidas, para não confundir com o "C2026" do copyright.
     */
    internal fun printedRarity(text: String): String? {
        val code = PRINTED_RARITY.find(text)?.groupValues?.get(1) ?: return null
        return code.takeIf { it in RARITY_CODES }
    }

    val RARITY_CODES = setOf(
        "C", "U", "R", "RR", "RRR", "AR", "SR", "SAR", "UR", "HR", "SSR", "CHR", "CSR", "ACE", "K", "PR", "TR", "MA", "S", "A",
        "MUR", "BWR",
    )

    private val PRINTED_RARITY = Regex("(?<![A-Za-z0-9])[A-Z]{0,2}\\d{1,3}\\s*[/|]\\s*[A-Z]{0,2}\\d{2,3}\\s+([A-Z]{1,3})(?![A-Za-z0-9])")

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
    private val NAME_BRACKETS = charArrayOf('「', '」', '『', '』', '【', '】', '[', ']', '(', ')', '|', ' ')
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
