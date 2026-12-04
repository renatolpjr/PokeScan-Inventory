package br.com.pokescan.inventory.domain.inventory.naming

/**
 * Dicionários do asset `latin_names.tsv` (gerado por `tools/latin-names/build_latin_names.py`).
 *
 * - [species]: espécie pelo nome em japonês/chinês → nome em inglês (o mesmo do TCG no Brasil).
 * - [cardsEnglish]: nome completo de carta → inglês (itens da PokéAPI: Nest Ball, Rare Candy...).
 * - [cardsLocal]: nome completo de carta → nome latino da mesma carta no TCG indonésio
 *   (Treinadores traduzidos, mas em letras latinas).
 */
class LatinNameData(
    val species: Map<String, String>,
    val cardsEnglish: Map<String, String>,
    val cardsLocal: Map<String, String>,
) {
    companion object {
        val EMPTY = LatinNameData(emptyMap(), emptyMap(), emptyMap())
        private const val ZERO_WIDTH_NON_JOINER = '\u200C'
        private const val ZERO_WIDTH_SPACE = '\u200B'

        /** Chave de busca: NFKC, sem espaços nem pontos médios. */
        fun key(text: String): String =
            LatinScript.normalize(text).filterNot { it.isWhitespace() || it == '・' || it == '･' || it == '·' }

        /** Lê as linhas `S`/`C`/`L` do TSV; linhas vazias, comentários e linhas inválidas são ignorados. */
        fun parse(lines: Sequence<String>): LatinNameData {
            val species = HashMap<String, String>(4096)
            val english = HashMap<String, String>()
            val local = HashMap<String, String>()
            lines.forEach { raw ->
                val line = raw.filterNot { it == ZERO_WIDTH_NON_JOINER || it == ZERO_WIDTH_SPACE }.trimEnd('\r')
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val parts = line.split('\t')
                when (parts[0]) {
                    "S" -> if (parts.size >= 5) {
                        val name = parts[2]
                        (parts[3].split('|') + parts[4].split('|'))
                            .filter { it.isNotBlank() }
                            .forEach { species.putIfAbsent(key(it), name) }
                    }
                    "C" -> if (parts.size >= 4) english[key(parts[2])] = parts[3]
                    "L" -> if (parts.size >= 4) local[key(parts[2])] = parts[3]
                }
            }
            return LatinNameData(species, english, local)
        }
    }
}
