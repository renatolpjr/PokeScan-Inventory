package br.com.pokescan.inventory.core.model

data class ExportSettings(
    val status: ProductStatus = ProductStatus.DRAFT,
    val stockMin: Int = 2,
    val priceFormat: PriceFormat = PriceFormat.BR,
    val csvIncludeBom: Boolean = true,
    val csvMode: CsvMode = CsvMode.ENXUTO,
)

data class CatalogSettings(
    val catalogLanguage: String = "pt-br",
    val defaultCondition: Condition = Condition.NM,
    val defaultCardVersion: CardVersion = CardVersion.NORMAL,
    val defaultLanguage: String = "Português",
)

data class RecognitionSettings(
    val lowConfidenceFallbackEnabled: Boolean = false,
    val lowConfidenceFallbackConsent: Boolean = false,
)
