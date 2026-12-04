package br.com.pokescan.inventory.data.inventory.work

/** "036/103" e "36" são o mesmo número de carta (só a parte antes da barra, sem zeros à esquerda). */
internal fun sameNumber(catalogNumber: String?, printedNumber: String?): Boolean {
    val a = catalogNumber?.substringBefore('/')?.let(::bareNumber) ?: return false
    val b = printedNumber?.let(::bareNumber) ?: return false
    return a.isNotEmpty() && a == b
}

/**
 * Numeração do item: a completa do catálogo; se o catálogo não tem o total (PokéWallet) e o rodapé
 * lido é o mesmo número, a do rodapé como impressa ("246/208", "036/103", com os zeros).
 */
internal fun printedFullNumber(catalogNumber: String?, printedNumber: String?, printedTotal: String?): String? {
    if (catalogNumber == null) return null
    if ('/' in catalogNumber) return catalogNumber
    if (printedTotal.isNullOrBlank() || !sameNumber(catalogNumber, printedNumber)) return catalogNumber
    val number = printedNumber!!.trim().uppercase()
    // Mantém o número como impresso (com zeros) desde que não seja mais curto que o do catálogo.
    val shown = if (number.length >= catalogNumber.length) number else catalogNumber
    return "$shown/${printedTotal.trim().uppercase()}"
}

private fun bareNumber(value: String): String {
    val v = value.trim().uppercase()
    val letters = v.takeWhile { it.isLetter() }
    val digits = v.drop(letters.length).trimStart('0').ifEmpty { if (v.drop(letters.length).isNotEmpty()) "0" else "" }
    return letters + digits
}
