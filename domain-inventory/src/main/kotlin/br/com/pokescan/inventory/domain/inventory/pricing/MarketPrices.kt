package br.com.pokescan.inventory.domain.inventory.pricing

/** Uma carta como o MYP Cards a devolve (só o que o app usa). Preços em BRL. */
data class MypProduct(
    val internalCode: Long,
    val cardCode: String,
    val editionCode: String?,
    val minPrice: Double?,
    val avgPrice: Double?,
    val prices: List<MypPrintingPrice>,
    val link: String?,
)

/** Menor preço NM de uma combinação idioma + impressão ("English", "Foil"...). */
data class MypPrintingPrice(
    val language: String,
    val printing: String,
    val minPrice: Double,
)

/** Faixa de preço salva para uma carta em um idioma. */
data class MarketPriceRange(
    val min: Double?,
    val avg: Double?,
    val max: Double?,
) {
    val isEmpty: Boolean get() = min == null && avg == null && max == null
}

object MarketPriceCalculator {

    /** Idioma do inventário (`pt`, `en`, `ja`...) → nome do idioma no MYP Cards. */
    fun mypLanguage(languageCode: String): String? = when (languageCode.substringBefore('-').lowercase()) {
        "pt" -> "Portuguese"
        "en" -> "English"
        "ja" -> "Japanese"
        "zh" -> "Chinese"
        "ko" -> "Korean"
        "es" -> "Spanish"
        "fr" -> "French"
        "de" -> "German"
        "it" -> "Italian"
        else -> null
    }

    /**
     * Mínimo, médio e máximo para uma carta no idioma do item.
     *
     * - Português/inglês: mínimo e médio são os do MYP (`min_price`/`avg_price`, cartas NM e não
     *   graduadas em PT, EN ou PT-EN; o médio é ponderado pela quantidade à venda).
     * - Outros idiomas (o MYP não calcula médio para eles): usa só as ofertas daquele idioma.
     * - Máximo: a API não traz o maior preço à venda. Usamos o maior "menor preço" entre as
     *   impressões do idioma (Normal, Foil, Full-Art...), nunca abaixo do médio — como o médio é
     *   ponderado pelas ofertas, existe oferta pelo menos tão cara quanto ele.
     */
    fun rangeFor(product: MypProduct, languageCode: String): MarketPriceRange {
        val code = languageCode.substringBefore('-').lowercase()
        val mainLanguages = setOf("Portuguese", "English")
        if (code == "pt" || code == "en") {
            val floors = product.prices.filter { it.language in mainLanguages }.map { it.minPrice }
            val min = product.minPrice ?: floors.minOrNull()
            val avg = product.avgPrice ?: floors.takeIf { it.isNotEmpty() }?.average()
            val max = listOfNotNull(floors.maxOrNull(), avg, min).maxOrNull()
            return MarketPriceRange(min?.round2(), avg?.round2(), max?.round2())
        }
        val language = mypLanguage(code)
        val floors = product.prices.filter { it.language == language }.map { it.minPrice }
        if (floors.isEmpty()) return MarketPriceRange(null, null, null)
        return MarketPriceRange(
            min = floors.min().round2(),
            avg = floors.average().round2(),
            max = floors.max().round2(),
        )
    }

    /** Texto da API ("15.00") → número; `null` para vazio ou inválido. */
    fun parsePrice(raw: String?): Double? = raw?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

    private fun Double.round2(): Double = Math.round(this * 100.0) / 100.0
}
