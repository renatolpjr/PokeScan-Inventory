package br.com.pokescan.inventory.domain.inventory.naming

/**
 * Ideogramas (kanji/hanzi) → letras latinas. No app, o ICU do Android (`Han-Latin`, Android 10+);
 * nos testes, qualquer implementação. Devolve null quando não sabe converter.
 */
fun interface HanTransliterator {
    fun toLatin(text: String): String?
}

/** Hiragana e katakana → romaji (Hepburn simplificado, sem acentos). */
object KanaRomanizer {

    private val DIGRAPHS = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo", "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho", "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo", "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo", "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo", "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo", "しぇ" to "she", "ちぇ" to "che", "じぇ" to "je",
        "てぃ" to "ti", "でぃ" to "di", "とぅ" to "tu", "どぅ" to "du", "ふぁ" to "fa", "ふぃ" to "fi",
        "ふぇ" to "fe", "ふぉ" to "fo", "うぃ" to "wi", "うぇ" to "we", "うぉ" to "wo", "ゔぁ" to "va",
        "ゔぃ" to "vi", "ゔぇ" to "ve", "ゔぉ" to "vo", "つぁ" to "tsa", "つぃ" to "tsi", "つぇ" to "tse",
        "つぉ" to "tso", "いぇ" to "ye", "でゅ" to "dyu", "てゅ" to "tyu", "ふゅ" to "fyu",
    )

    private val MONOGRAPHS = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゆ' to "yu", 'よ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'ゐ' to "i", 'ゑ' to "e", 'を' to "o", 'ん' to "n",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        'ゔ' to "vu", 'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o",
        'ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo", 'ゎ' to "wa",
    )

    fun isKana(c: Char): Boolean = c in 'ぁ'..'ゟ' || c in 'ァ'..'ヺ' || c == 'ー'

    /** Katakana → hiragana (mesma tabela para os dois). */
    private fun toHiragana(c: Char): Char = if (c in 'ァ'..'ヶ') (c.code - 0x60).toChar() else c

    /** Converte só os trechos em kana; o resto do texto fica como está. */
    fun romanize(text: String): String {
        val s = text.map(::toHiragana).joinToString("")
        val out = StringBuilder()
        var i = 0
        var doubleNext = false
        while (i < s.length) {
            val c = s[i]
            if (c == 'っ') {
                doubleNext = true
                i++
                continue
            }
            if (c == 'ー') {
                // Vogal longa: repete a última vogal ("ボール" → "booru").
                out.lastOrNull()?.takeIf { it in "aeiou" }?.let { out.append(it) }
                i++
                continue
            }
            val pair = if (i + 1 < s.length) DIGRAPHS[s.substring(i, i + 2)] else null
            val roman = pair ?: MONOGRAPHS[c]
            if (roman == null) {
                out.append(c)
                doubleNext = false
                i++
                continue
            }
            if (doubleNext) {
                out.append(if (roman.startsWith("ch")) 't' else roman[0])
                doubleNext = false
            }
            out.append(roman)
            i += if (pair != null) 2 else 1
        }
        return out.toString()
    }
}
