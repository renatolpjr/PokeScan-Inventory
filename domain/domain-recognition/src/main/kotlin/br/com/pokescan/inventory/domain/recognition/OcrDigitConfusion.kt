package br.com.pokescan.inventory.domain.recognition

/**
 * Dígitos que o OCR troca entre si no rodapé (fonte pequena, reflexo do holo). Caso real: o "1"
 * fino das cartas `/071` lido como "0" (`012/070`). Serve para não descartar a carta certa por
 * um dígito do total lido errado e para procurar também as coleções "vizinhas" do total lido.
 */
object OcrDigitConfusion {

    /** Pares simétricos de dígitos parecidos na fonte do rodapé. */
    private val CONFUSABLE: Map<Char, Set<Char>> = run {
        val pairs = listOf('0' to '1', '1' to '7', '0' to '8', '3' to '8', '5' to '6', '6' to '8', '8' to '9')
        val map = mutableMapOf<Char, MutableSet<Char>>()
        pairs.forEach { (a, b) ->
            map.getOrPut(a) { mutableSetOf() } += b
            map.getOrPut(b) { mutableSetOf() } += a
        }
        map
    }

    /**
     * Totais que diferem do lido em exatamente um dígito parecido (70 → 71, 78, 10...), sem o
     * próprio total e sem zero. A comparação é feita na largura impressa (3 dígitos): "070".
     */
    fun neighbours(total: Int): List<Int> {
        if (total <= 0) return emptyList()
        val digits = total.toString().padStart(PRINTED_WIDTH, '0')
        return digits.indices.flatMap { i ->
            CONFUSABLE[digits[i]].orEmpty().map { swap -> digits.substring(0, i) + swap + digits.substring(i + 1) }
        }.mapNotNull { it.toIntOrNull() }.filter { it > 0 && it != total }.distinct()
    }

    /** [read] (lido pelo OCR) pode ser o [printed] com um dígito trocado? Iguais também contam. */
    fun compatible(read: Int, printed: Int): Boolean = read == printed || printed in neighbours(read)

    /**
     * Números de carta que diferem do lido em um dígito parecido ("17" → 117, 11, 77...), sem zeros
     * à esquerda. Caso real: o "1" inicial de `117/106` lido como letra (`D17`). Números com letras
     * (TG05, SV051) não têm vizinhos.
     */
    fun numberNeighbours(number: String?): List<String> {
        val value = number?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull() ?: return emptyList()
        return neighbours(value).map { it.toString() }
    }

    /** Os dois números (lido e do catálogo) só diferem por um dígito parecido? Iguais não contam. */
    fun similarNumber(read: String?, catalog: String?): Boolean {
        val a = read?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull() ?: return false
        val b = catalog?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull() ?: return false
        return a != b && b in neighbours(a)
    }

    private const val PRINTED_WIDTH = 3
}
