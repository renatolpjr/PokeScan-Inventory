package br.com.pokescan.inventory.domain.inventory.carddata

/**
 * Chave para achar a mesma carta em APIs com ids diferentes (TCGdex `me04-041`, PokéWallet
 * `pk_...`): sigla impressa da coleção + número da carta, com o total impresso e o nome para
 * desempate.
 */
data class CardLookupKey(
    val setCode: String?,
    /** Número como impresso (`041`, `TG05`...). */
    val number: String,
    val printedTotal: Int?,
    val name: String?,
) {
    /** "CRI-41": sigla e número normalizados. */
    val normalized: String
        get() = "${CardKeyNormalizer.setCode(setCode).orEmpty()}-${CardKeyNormalizer.number(number).orEmpty()}"
}

object CardKeyNormalizer {

    private val NUMBER = Regex("^([A-Z]*)0*(\\d+)([A-Z]*)$")

    /** "cri" / "C.R.I" / " SV3pt5 " → "CRI" / "CRI" / "SV3PT5"; vazio → null. */
    fun setCode(raw: String?): String? =
        raw?.uppercase()?.filter { it.isLetterOrDigit() }?.takeIf { it.isNotEmpty() }

    /**
     * Número sem o total e sem zeros à esquerda: "041/086" → "41", "041" → "41", "TG05" → "TG5",
     * "SWSH001" → "SWSH1", "000" → "0". Formatos não numéricos voltam só em maiúsculas.
     */
    fun number(raw: String?): String? {
        val cleaned = raw?.substringBefore('/')?.uppercase()?.filter { it.isLetterOrDigit() }
            ?.takeIf { it.isNotEmpty() } ?: return null
        val match = NUMBER.matchEntire(cleaned) ?: return cleaned
        val (prefix, digits, suffix) = match.destructured
        return prefix + digits + suffix
    }

    /** Total impresso em "041/086" → 86; sem barra ou não numérico → null. */
    fun printedTotal(raw: String?): Int? {
        if (raw == null || '/' !in raw) return null
        return raw.substringAfter('/').filter { it.isDigit() }.toIntOrNull()
    }

    /** Nome para comparação: minúsculas, sem acentos nem pontuação. */
    fun name(raw: String?): String? {
        val text = raw ?: return null
        val noAccents = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(Regex("\\s+"), " ")
            .takeIf { it.isNotEmpty() }
    }

    /**
     * A carta de outra API ([setCode], [number], [printedTotal]) é a mesma da [key]?
     * - Número normalizado tem que bater.
     * - Com sigla dos dois lados, a sigla decide. Sem sigla, o total impresso decide.
     * - Sem sigla nem total, só aceita se o nome bater.
     */
    fun matches(key: CardLookupKey, setCode: String?, number: String?, printedTotal: Int?, name: String?): Boolean {
        if (number(key.number) == null || number(key.number) != number(number)) return false
        val keySet = setCode(key.setCode)
        // A PokéWallet às vezes põe o id numérico do grupo no lugar da sigla: não serve para comparar.
        val otherSet = setCode(setCode)?.takeUnless { code -> code.all { it.isDigit() } }
        if (keySet != null && otherSet != null) {
            if (keySet != otherSet) return false
            return key.printedTotal == null || printedTotal == null || key.printedTotal == printedTotal
        }
        if (key.printedTotal != null && printedTotal != null) return key.printedTotal == printedTotal
        val keyName = name(key.name)
        val otherName = name(name)
        return keyName != null && otherName != null && (otherName.startsWith(keyName) || keyName.startsWith(otherName))
    }

    /** Consulta de texto para a busca da API de backup: "CRI 041" ou, sem sigla, "Gourgeist ex 041". */
    fun searchQuery(key: CardLookupKey): String? {
        val set = setCode(key.setCode)
        val number = key.number.trim().takeIf { it.isNotEmpty() } ?: return null
        return if (set != null) "$set $number" else key.name?.trim()?.takeIf { it.isNotEmpty() }?.let { "$it $number" }
    }
}
