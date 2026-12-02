package br.com.pokescan.inventory.domain.inventory

/** Converte o idioma do catálogo TCGdex (`pt-br`, `en`, `ja`...) nos campos do inventário. */
object CatalogLanguages {

    fun skuCode(catalogLanguage: String): String =
        catalogLanguage.substringBefore('-').lowercase().ifBlank { "pt" }

    fun displayName(catalogLanguage: String): String = when (skuCode(catalogLanguage)) {
        "pt" -> "Português"
        "en" -> "Inglês"
        "ja" -> "Japonês"
        "es" -> "Espanhol"
        "fr" -> "Francês"
        "de" -> "Alemão"
        "it" -> "Italiano"
        else -> catalogLanguage
    }
}
