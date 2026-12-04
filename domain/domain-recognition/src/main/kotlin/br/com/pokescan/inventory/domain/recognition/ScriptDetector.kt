package br.com.pokescan.inventory.domain.recognition

/**
 * Detecta a escrita do texto lido pelo OCR, para escolher o catálogo quando o rodapé não traz o
 * idioma: kana (hiragana/katakana) só existe em japonês; ideogramas sem kana indicam chinês.
 */
object ScriptDetector {

    /** "ja", "zh" ou null (latina/indefinida). Exige 2+ caracteres para ignorar ruído do OCR. */
    fun detect(text: String): String? {
        var kana = 0
        var han = 0
        for (ch in text) {
            when (ch.code) {
                // "・" e "ー" ficam de fora: o OCR os produz a partir de pontos e traços em qualquer escrita.
                0x30FB, 0x30FC -> Unit
                in 0x3040..0x30FF -> kana++
                in 0x3400..0x4DBF, in 0x4E00..0x9FFF -> han++
            }
        }
        return when {
            // Carta japonesa tem muito kana (nome em katakana, texto em hiragana). Em carta chinesa o
            // leitor japonês às vezes troca um ou outro ideograma por kana: exige uma fração mínima.
            kana >= MIN_CHARS && kana * KANA_SHARE_DIVISOR >= han -> "ja"
            han >= MIN_CHARS -> "zh"
            else -> null
        }
    }

    private const val MIN_CHARS = 2

    /** Kana precisa ser ao menos 1/4 dos ideogramas para a carta contar como japonesa. */
    private const val KANA_SHARE_DIVISOR = 4
}
