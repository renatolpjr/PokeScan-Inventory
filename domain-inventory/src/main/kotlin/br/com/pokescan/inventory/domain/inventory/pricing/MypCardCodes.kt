package br.com.pokescan.inventory.domain.inventory.pricing

/**
 * Formato do código de carta do MYP Cards para UMA coleção.
 *
 * O código é `prefixo + número + sufixoDoTotal`, por exemplo `pokemon_cri_041/086`,
 * `pokemon_tr_028/82` ou `pokemon_n2_026` (sem total). O padrão muda de coleção para coleção
 * (zeros à esquerda no número e/ou no total, total ausente, sigla diferente da impressa e até
 * erros de digitação no prefixo), por isso ele é aprendido a partir das respostas da API.
 *
 * @param prefix tudo antes do número, ex.: `pokemon_cri_`.
 * @param numberWidth largura do número com zeros à esquerda (3 em `041`); `null` quando ainda
 *   não se sabe (o número aprendido não tinha zero à esquerda, ex.: `102`).
 * @param totalSuffix o que vem depois do número, ex.: `/086`; `""` quando o código não tem total;
 *   `null` quando ainda não se sabe.
 * @param lowercaseLetters o número tem letras minúsculas no MYP (`tg11`, `swsh103`).
 */
data class MypCodeFormat(
    val prefix: String,
    val numberWidth: Int?,
    val totalSuffix: String?,
    val lowercaseLetters: Boolean = false,
)

/** Regras puras de montagem e aprendizado dos códigos do MYP Cards. */
object MypCardCodes {

    const val GAME = "pokemon"

    /**
     * Prefixo padrão a partir da sigla (`CRI` → `pokemon_cri_`). Siglas de subcoleção da TCGdex
     * como `BRS:TG` usam a coleção principal (`pokemon_brs_`), como no MYP.
     */
    fun defaultPrefix(editionCode: String): String =
        "${GAME}_${normalizeEdition(editionCode).lowercase()}_"

    /** Prefixo com a sigla como impressa (com ponto), tentado depois do normal. */
    private fun rawPrefix(editionCode: String): String =
        "${GAME}_${editionCode.trim().substringBefore(':').lowercase()}_"

    /**
     * Sigla como o MYP usa: sem ponto, espaço nem hífen ("CSV9.5C" → "CSV95C", como em
     * `pokemon_csv95c_246/208`), sem a subcoleção da TCGdex ("BRS:TG" → "BRS").
     */
    fun normalizeEdition(editionCode: String): String =
        editionCode.trim().substringBefore(':').uppercase().replace(".", "").replace(" ", "").replace("-", "")

    /** Número sem zeros à esquerda e em maiúsculas (`041` → `41`, `tg05` → `TG05`, `000` → `0`). */
    fun normalizeNumber(raw: String): String {
        val trimmed = raw.trim().uppercase()
        val match = LEADING_LETTERS_DIGITS.matchEntire(trimmed) ?: return trimmed
        val (letters, digits) = match.destructured
        if (digits.isEmpty()) return trimmed
        return letters + (digits.trimStart('0').ifEmpty { "0" })
    }

    /**
     * Separa um código em formato. Devolve `null` se o número do código não for o [localId]
     * informado (assim um resultado de outra carta nunca ensina formato errado).
     */
    fun learn(cardCode: String, localId: String): MypCodeFormat? {
        val match = CODE_REGEX.matchEntire(cardCode.trim()) ?: return null
        val prefix = match.groupValues[1]
        val number = match.groupValues[2]
        val total = match.groupValues[3]
        if (normalizeNumber(number) != normalizeNumber(localId)) return null
        val bare = normalizeNumber(number)
        val padded = number.length > bare.length && number.all { it.isDigit() }
        return MypCodeFormat(
            prefix = prefix,
            numberWidth = if (padded) number.length else null,
            totalSuffix = total,
            lowercaseLetters = number.any { it.isLetter() } && number == number.lowercase(),
        )
    }

    /**
     * Junta o que já se sabia com o que acabou de ser aprendido: um número sem zero à esquerda
     * (ex.: `102`) não apaga a largura 3 aprendida com `041`, desde que o prefixo seja o mesmo.
     */
    fun merge(previous: MypCodeFormat?, learned: MypCodeFormat): MypCodeFormat {
        if (previous == null || previous.prefix != learned.prefix) return learned
        return learned.copy(
            numberWidth = learned.numberWidth ?: previous.numberWidth,
            totalSuffix = learned.totalSuffix ?: previous.totalSuffix,
            lowercaseLetters = learned.lowercaseLetters || previous.lowercaseLetters,
        )
    }

    /** Número da carta no código (`pokemon_cri_041/086` → `041`); `null` se não reconhecer. */
    fun numberOf(cardCode: String): String? = CODE_REGEX.matchEntire(cardCode.trim())?.groupValues?.get(2)

    /** Prefixo do código (`pokemon_cri_041/086` → `pokemon_cri_`). */
    fun prefixOf(cardCode: String): String? = CODE_REGEX.matchEntire(cardCode.trim())?.groupValues?.get(1)

    /** Total do código sem zeros (`pokemon_cri_041/086` → `86`); `null` sem total. */
    fun totalOf(cardCode: String): String? =
        CODE_REGEX.matchEntire(cardCode.trim())?.groupValues?.get(3)
            ?.removePrefix("/")?.takeIf { it.isNotEmpty() }?.let(::normalizeNumber)

    /**
     * Códigos candidatos, do mais provável para o menos provável, sem repetição.
     *
     * Com um [learned] completo sai um único código. Sem ele são tentadas as variações de zeros
     * à esquerda, na ordem da frequência medida em 176 coleções (dez/2026): `041/86` (a maioria),
     * `041/086`, `41/86`, `41/086` e, por último, sem total (`041`).
     */
    fun candidates(
        localId: String,
        printedTotal: Int?,
        editionCode: String?,
        learned: MypCodeFormat?,
        maxCandidates: Int = 5,
    ): List<String> {
        val numeric = normalizeNumber(localId).all { it.isDigit() }
        // Números com letras (TG05, SWSH103) vão como impressos; só os numéricos perdem os zeros.
        val bare = if (numeric) normalizeNumber(localId) else localId.trim().uppercase()
        val out = LinkedHashSet<String>()

        fun numberVariants(width: Int?): List<String> = when {
            !numeric -> listOf(if (learned?.lowercaseLetters == true) bare.lowercase() else bare)
            width != null -> listOf(bare.padStart(width, '0'))
            else -> listOf(bare.padStart(3, '0'), bare)
        }

        if (learned != null) {
            val totals = when (val suffix = learned.totalSuffix) {
                null -> totalVariants(printedTotal)
                else -> listOf(suffix)
            }
            for (number in numberVariants(learned.numberWidth)) {
                for (total in totals) out += learned.prefix + number + total
            }
        }

        val prefixes = buildList {
            if (editionCode != null) add(defaultPrefix(editionCode))
            if (learned != null && learned.prefix !in this) add(learned.prefix)
            if (editionCode != null && rawPrefix(editionCode) !in this) add(rawPrefix(editionCode))
        }
        for (prefix in prefixes) {
            val padded = if (numeric) bare.padStart(3, '0') else bare
            val totals = totalVariants(printedTotal)
            val padTotal = totals.getOrNull(0)
            val rawTotal = totals.getOrNull(1) ?: padTotal
            if (padTotal != null) {
                out += prefix + padded + rawTotal
                out += prefix + padded + padTotal
                out += prefix + bare + rawTotal
                out += prefix + bare + padTotal
            }
            out += prefix + padded
            if (bare != padded) out += prefix + bare
        }
        return out.take(maxCandidates)
    }

    private fun totalVariants(printedTotal: Int?): List<String> {
        if (printedTotal == null || printedTotal <= 0) return emptyList()
        val padded = "/" + printedTotal.toString().padStart(3, '0')
        val raw = "/$printedTotal"
        return listOf(padded, raw).distinct()
    }

    /**
     * Escolhe, entre os resultados de uma busca por nome, a carta que é a mesma do catálogo:
     * mesmo número e, nesta ordem, mesmo prefixo já aprendido, mesma sigla de edição, mesmo
     * total impresso. Se ainda sobrar mais de uma possibilidade, não escolhe (melhor sem preço
     * do que o preço de outra carta).
     */
    fun pickFromSearch(
        results: List<MypProduct>,
        localId: String,
        printedTotal: Int?,
        editionCodes: Collection<String>,
        learnedPrefix: String?,
    ): MypProduct? {
        val wanted = normalizeNumber(localId)
        val sameNumber = results.filter { product ->
            numberOf(product.cardCode)?.let(::normalizeNumber) == wanted
        }
        if (sameNumber.isEmpty()) return null

        learnedPrefix?.let { prefix ->
            sameNumber.filter { prefixOf(it.cardCode) == prefix }.singleOrNull()?.let { return it }
        }

        val codes = editionCodes.map(::normalizeEdition).toSet()
        val byEdition = sameNumber.filter { product ->
            product.editionCode?.let(::normalizeEdition) in codes ||
                codes.any { prefixOf(product.cardCode) == defaultPrefix(it) }
        }
        if (byEdition.size == 1) return byEdition.single()
        val pool = byEdition.ifEmpty { sameNumber }

        val total = printedTotal?.toString()
        if (total != null) {
            val byTotal = pool.filter { totalOf(it.cardCode) == total }
            if (byTotal.size == 1) return byTotal.single()
        }
        return if (byEdition.isEmpty() && sameNumber.size == 1 && total == null) sameNumber.single() else null
    }

    private val LEADING_LETTERS_DIGITS = Regex("^([A-Z]*)(\\d*)$")

    /** `prefixo_` + número (sem `_` nem `/`) + `/total` opcional. */
    private val CODE_REGEX = Regex("^(.+_)([^_/]+)(/[^/]+)?$")
}
