package br.com.pokescan.inventory.domain.inventory.naming

import java.text.Normalizer

/** Quais nomes precisam de uma versão em letras latinas (japonês, chinês, coreano, tailandês). */
object LatinScript {

    private val NON_LATIN_SCRIPTS = setOf(
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.THAI,
    )

    /** Idiomas de catálogo cujos nomes vêm em ideogramas/kana. */
    val IDEOGRAPHIC_LANGUAGES = setOf("ja", "zh-tw", "zh-cn", "zh", "ko", "th")

    /** O texto tem algum caractere japonês, chinês, coreano ou tailandês. */
    fun needsLatin(text: String?): Boolean {
        if (text.isNullOrEmpty()) return false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.UnicodeScript.of(cp) in NON_LATIN_SCRIPTS) return true
            // "ー" (prolongamento) e "・" são COMMON, mas só aparecem em japonês.
            if (cp == 'ー'.code || cp == '・'.code) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /** NFKC: "ｅｘ" → "ex", "（" → "(", "＆" → "&". */
    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).trim()
}
