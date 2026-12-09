package br.com.pokescan.inventory.domain.recognition

import java.text.Normalizer

/**
 * Comparação de nomes lidos pelo OCR com os do catálogo, em qualquer escrita. Antes só A–Z e
 * dígitos sobravam: um nome japonês ("ナマケロ") virava texto vazio e "casava" com qualquer carta.
 */
object CardNameMatch {

    /** Maiúsculas, sem acentos, só letras (qualquer escrita) e dígitos: "「ナマケロ" → "ナマケロ". */
    fun normalize(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return decomposed.uppercase().filter { it.isLetterOrDigit() }
    }

    /**
     * O nome lido ([read], ao menos [MIN_LENGTH] caracteres úteis) está contido no do catálogo, ou
     * o do catálogo está no lido com pouca sujeira em volta ("でライボルド" × "ライボルト"). ゛/゜
     * saem na normalização, então "パ" lido no lugar de "バ" ainda casa.
     */
    fun matches(catalogName: String?, read: String?): Boolean {
        val r = normalize(read).takeIf { it.length >= MIN_LENGTH } ?: return false
        val name = normalize(catalogName).takeIf { it.isNotEmpty() } ?: return false
        if (name.contains(r)) return true
        return name.length >= MIN_LENGTH && r.length - name.length <= MAX_EXTRA_READ && r.contains(name)
    }

    /** Caracteres a mais que a leitura pode ter em volta do nome do catálogo. */
    private const val MAX_EXTRA_READ = 2

    /** Menos que isso casa com nomes demais. */
    private const val MIN_LENGTH = 3
}
