package br.com.pokescan.inventory.domain.recognition

/**
 * Casa a marca de coleção lida pelo OCR com as siglas do catálogo quando a leitura veio torta.
 * Caso real (Pikachu chinês, "30th C"): o OCR leu `J301C`, `J30h C` e, no Eevee "csv9.5 C", `HV95C`.
 *
 * Distância de edição ponderada: trocas comuns do OCR (1↔T/I/L, 0↔O, 5↔S, 8↔B, 2↔Z, C↔G) custam
 * meio ponto; as demais operações, um. A marca de regulamentação grudada na frente (`J301C`) pode
 * ser ignorada. Só aceita o melhor quando ele está a no máximo [MAX_DISTANCE] e é único.
 */
object SetCodeMatcher {
    const val MAX_DISTANCE = 2.0

    fun normalize(code: String): String =
        code.uppercase().replace(".", "").replace(" ", "").replace("-", "").replace('O', '0')

    /** Menor distância entre a leitura (com e sem a letra de regulamentação na frente) e a sigla. */
    fun distance(read: String, printedCode: String): Double {
        val a = normalize(read)
        val b = normalize(printedCode)
        val withoutRegulation = if (a.length >= 3 && a[0] in REGULATION_MARKS && a[1].isDigit()) a.drop(1) else null
        return listOfNotNull(a, withoutRegulation).minOf { weightedLevenshtein(it, b) }
    }

    /**
     * Escolhe a sigla de [codes] mais próxima de [read]. Devolve null se nenhuma está perto o
     * bastante ou se há empate no melhor (ambíguo: melhor deixar a comparação visual decidir).
     */
    fun <T> best(read: String, codes: List<Pair<T, String>>): T? {
        if (normalize(read).length < 2) return null
        val scored = codes.map { (item, code) -> item to distance(read, code) }.sortedBy { it.second }
        val first = scored.firstOrNull() ?: return null
        if (first.second > MAX_DISTANCE) return null
        val second = scored.getOrNull(1)
        if (second != null && second.second <= first.second) return null
        return first.first
    }

    private fun weightedLevenshtein(a: String, b: String): Double {
        var previous = DoubleArray(b.length + 1) { it.toDouble() }
        for (i in 1..a.length) {
            val current = DoubleArray(b.length + 1)
            current[0] = i.toDouble()
            for (j in 1..b.length) {
                val substitution = when {
                    a[i - 1] == b[j - 1] -> 0.0
                    similar(a[i - 1], b[j - 1]) -> 0.5
                    else -> 1.0
                }
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + substitution)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun similar(x: Char, y: Char): Boolean = SIMILAR.any { (p, q) -> (x == p && y == q) || (x == q && y == p) }

    private val SIMILAR = listOf('1' to 'T', '1' to 'I', '1' to 'L', 'I' to 'L', '0' to 'D', '5' to 'S', '8' to 'B', '2' to 'Z', 'C' to 'G', '6' to 'G')
    private val REGULATION_MARKS = setOf('D', 'E', 'F', 'G', 'H', 'I', 'J', 'K')
}
