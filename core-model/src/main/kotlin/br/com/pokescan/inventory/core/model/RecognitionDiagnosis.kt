package br.com.pokescan.inventory.core.model

/** Por que uma carta não foi identificada (ou ficou para revisão). */
enum class RecognitionIssue {
    /** O OCR não leu texto útil (reflexo do holo/sleeve, foto tremida, carta pequena na foto). */
    TEXTO_ILEGIVEL,

    /** As bordas da carta não foram encontradas e a foto caiu no recorte central. */
    RECORTE_FALHOU,

    /** O idioma da carta (rodapé ou escrita CJK) não tem catálogo sincronizado. [RecognitionDiagnosis.detail] = idioma. */
    CATALOGO_IDIOMA_AUSENTE,

    /** A sigla foi lida, mas a coleção não está no catálogo. [RecognitionDiagnosis.detail] = sigla. */
    COLECAO_NAO_SINCRONIZADA,

    /** Algo foi lido, mas nenhuma carta do catálogo bate. [RecognitionDiagnosis.detail] = o que foi lido. */
    SEM_CANDIDATAS,

    /** Há candidata, mas sem confiança para aprovar sozinha. */
    BAIXA_CONFIANCA,
}

/**
 * Motivo estruturado do resultado do reconhecimento, persistido no item como texto
 * (`CODIGO` ou `CODIGO:detalhe`) para a UI sugerir o que fazer.
 */
data class RecognitionDiagnosis(
    val issue: RecognitionIssue,
    val detail: String? = null,
) {
    fun encode(): String = if (detail.isNullOrBlank()) issue.name else "${issue.name}:$detail"

    companion object {
        fun decode(value: String?): RecognitionDiagnosis? {
            if (value.isNullOrBlank()) return null
            val code = value.substringBefore(':')
            val issue = RecognitionIssue.entries.firstOrNull { it.name == code } ?: return null
            val detail = value.substringAfter(':', missingDelimiterValue = "").ifBlank { null }
            return RecognitionDiagnosis(issue, detail)
        }
    }
}
