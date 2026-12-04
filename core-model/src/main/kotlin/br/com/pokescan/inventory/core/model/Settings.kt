package br.com.pokescan.inventory.core.model

data class ExportSettings(
    val status: ProductStatus = ProductStatus.DRAFT,
    val stockMin: Int = 2,
    val priceFormat: PriceFormat = PriceFormat.BR,
    val csvIncludeBom: Boolean = true,
    val csvMode: CsvMode = CsvMode.COMPLETO,
    val csvMarketPrice: MarketPriceField = MarketPriceField.AVG,
    val csvEncoding: CsvEncoding = if (csvIncludeBom) CsvEncoding.UTF8_BOM else CsvEncoding.UTF8,
    val csvSeparator: CsvSeparator = CsvSeparator.COMMA,
)

data class CatalogSettings(
    // "pt" = catálogo do TCG físico em português. "pt-br" na TCGdex só tem o TCG Pocket (digital).
    val catalogLanguage: String = "pt",
    val defaultCondition: Condition = Condition.NM,
    val defaultCardVersion: CardVersion = CardVersion.NORMAL,
    val defaultLanguage: String = "Português",
)

data class RecognitionSettings(
    val lowConfidenceFallbackEnabled: Boolean = false,
    val lowConfidenceFallbackConsent: Boolean = false,
)
