package br.com.pokescan.inventory.domain.inventory

/**
 * Identificação impressa da carta: coleção, sigla e numeração completa (ex.: "Caos Ascendente",
 * "CRI", "041/086").
 */
data class CardIdentity(
    val setName: String?,
    val setCode: String?,
    val fullNumber: String?,
) {
    /** "CRI 041/086 · Caos Ascendente", pulando o que faltar. */
    val summary: String
        get() = listOfNotNull(
            listOfNotNull(setCode, fullNumber).joinToString(" ").ifBlank { null },
            setName,
        ).joinToString(" · ")

    companion object {
        /**
         * Junta o número da carta com o total impresso da coleção, completando o total com zeros
         * até a largura do número ("41" + 86 → "41/86"; "041" + 86 → "041/086"; "TG05" fica só "TG05").
         */
        fun fullNumber(localId: String?, printedTotal: Int?): String? {
            val number = localId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (printedTotal == null || printedTotal <= 0 || !number.all { it.isDigit() }) return number
            // Cartas secretas (ex.: 210/198) também levam o total impresso.
            return "$number/${printedTotal.toString().padStart(number.length, '0')}"
        }
    }
}
