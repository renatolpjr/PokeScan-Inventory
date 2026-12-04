package br.com.pokescan.inventory.domain.inventory

/** De onde vem o catálogo de um idioma. */
enum class CatalogSource(val label: String) {
    TCGDEX("TCGdex"),
    POKEWALLET("PokéWallet"),
    ;

    companion object {
        fun fromName(value: String?): CatalogSource = entries.firstOrNull { it.name == value } ?: TCGDEX
    }
}

/**
 * Regras das coleções e cartas que vêm da PokéWallet em vez da TCGdex.
 *
 * - Ids próprios com o prefixo [POKEWALLET_PREFIX] (`pw-23599`, `pw-<hash da carta>`): não colidem
 *   com os da TCGdex (`me04`, `me04-041`) e dizem de onde a coleção/carta veio.
 * - Idiomas: a PokéWallet separa as coleções em `eng`, `jap` e `chn`/`che` (chinês simplificado,
 *   da China continental). O catálogo "Chinês" do app (`zh-tw`) recebe as coleções chinesas.
 *   Não há coleções em português.
 * - Imagens: `https://api.pokewallet.io/images/{id}?size=low`; exigem a chave e cada download conta
 *   na cota (100/hora no plano gratuito).
 */
object CatalogSources {
    const val POKEWALLET_PREFIX = "pw-"
    private const val POKEWALLET_IMAGES = "https://api.pokewallet.io/images/"

    fun isPokeWallet(id: String?): Boolean = id?.startsWith(POKEWALLET_PREFIX) == true

    /** Fonte de uma coleção ou carta pelo id. */
    fun sourceOf(id: String?): CatalogSource = if (isPokeWallet(id)) CatalogSource.POKEWALLET else CatalogSource.TCGDEX

    fun pokeWalletId(externalId: String): String = POKEWALLET_PREFIX + externalId

    /** Id da PokéWallet sem o prefixo do app (null se o id é da TCGdex). */
    fun externalId(id: String?): String? = id?.takeIf(::isPokeWallet)?.removePrefix(POKEWALLET_PREFIX)

    /** Idiomas de coleção da PokéWallet que alimentam cada catálogo do app (vazio = não oferece). */
    fun pokeWalletLanguages(catalogLanguage: String): List<String> = when (catalogLanguage) {
        "en" -> listOf("eng")
        "ja" -> listOf("jap")
        "zh-tw", "zh-cn", "zh" -> listOf("chn", "che")
        else -> emptyList()
    }

    fun supportsPokeWallet(catalogLanguage: String): Boolean = pokeWalletLanguages(catalogLanguage).isNotEmpty()

    /** URL base gravada em `catalog_cards.imageBase` para uma carta da PokéWallet. */
    fun pokeWalletImageBase(externalId: String): String = POKEWALLET_IMAGES + externalId

    fun isPokeWalletImage(url: String?): Boolean = url?.startsWith(POKEWALLET_IMAGES) == true

    /**
     * URL da imagem em baixa resolução a partir de `imageBase`: na TCGdex acrescenta `/low.webp`;
     * na PokéWallet usa `?size=low`.
     */
    fun lowResImage(imageBase: String?): String? = when {
        imageBase.isNullOrBlank() -> null
        isPokeWalletImage(imageBase) -> "$imageBase?size=low"
        else -> "$imageBase/low.webp"
    }

    /**
     * Nome da PokéWallet sem a sigla e o número entre parênteses ("Eevee ex (CSV9.5C 246)" →
     * "Eevee ex"). Coleções baixadas antes da limpeza no catálogo ainda têm o sufixo.
     */
    fun cleanPokeWalletName(name: String): String =
        name.replace(NAME_CODE_SUFFIX, "").trim().ifEmpty { name }

    private val NAME_CODE_SUFFIX = Regex("""\s*\([A-Za-z0-9.\-]+\s+[A-Za-z]{0,3}\d+[A-Za-z]?\)$""")
}
