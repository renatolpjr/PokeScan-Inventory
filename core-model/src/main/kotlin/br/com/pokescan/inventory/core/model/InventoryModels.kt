package br.com.pokescan.inventory.core.model

data class InventoryBatch(
    val id: String,
    val name: String,
    val status: BatchStatus = BatchStatus.OPEN,
    val sourceType: SourceType,
    val totalItems: Int = 0,
    val reviewedItems: Int = 0,
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class ScannedCardItem(
    val id: String,
    val batchId: String,
    val tcgdexId: String,
    val sku: String,
    val skuManuallyEdited: Boolean = false,
    val name: String,
    val expansion: String? = null,
    val cardNumber: String? = null,
    val rarity: String? = null,
    val tcgdexImageUrl: String? = null,
    val language: String = "Português",
    val languageCode: String = "pt",
    val condition: Condition = Condition.NM,
    val cardVersion: CardVersion = CardVersion.NORMAL,
    val stock: Int = 1,
    val price: Double? = null,
    val costPrice: Double? = null,
    val localPhotoUri: String? = null,
    val confidenceScore: Int = 0,
    val reviewStatus: ReviewStatus = ReviewStatus.NEEDS_REVIEW,
    val createdAt: Long,
    val updatedAt: Long,
    /** Motivo da não identificação/revisão (null quando aprovada ou confirmada). */
    val recognitionIssue: RecognitionDiagnosis? = null,
    /** O preço de venda veio do MYP Cards (é atualizado junto com o preço de mercado). */
    val priceFromMarket: Boolean = false,
    /**
     * Nome impresso em ideogramas/kana (cartas japonesas e chinesas). [name] é sempre o nome em
     * letras latinas; este campo é derivado da carta do catálogo ao gravar (ver `ItemNameRules`).
     */
    val originalName: String? = null,
)
