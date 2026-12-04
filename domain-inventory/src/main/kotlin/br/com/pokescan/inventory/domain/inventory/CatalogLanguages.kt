package br.com.pokescan.inventory.domain.inventory

/** Converte o idioma do catálogo TCGdex (`pt`, `en`, `ja`...) nos campos do inventário. */
object CatalogLanguages {

    /**
     * Catálogos principais do app, com os códigos da TCGdex.
     * Atenção: na TCGdex o português do TCG físico é `pt`; `pt-br` contém só o TCG Pocket.
     * O chinês com imagens disponíveis é o tradicional (`zh-tw`).
     */
    val PRIMARY_CATALOGS = listOf("pt", "en", "ja", "zh-tw")

    fun skuCode(catalogLanguage: String): String =
        catalogLanguage.substringBefore('-').lowercase().ifBlank { "pt" }

    /** Código do item ("pt", "zh") → catálogo local ("pt", "zh-tw"). */
    fun catalogCode(languageCode: String): String = when (val code = languageCode.trim().lowercase()) {
        "zh", "zh-cn" -> "zh-tw"
        "" -> "pt"
        else -> code
    }

    fun displayName(catalogLanguage: String): String = when (skuCode(catalogLanguage)) {
        "pt" -> "Português"
        "en" -> "Inglês"
        "ja" -> "Japonês"
        "es" -> "Espanhol"
        "fr" -> "Francês"
        "de" -> "Alemão"
        "it" -> "Italiano"
        "zh" -> "Chinês"
        else -> catalogLanguage
    }
}
