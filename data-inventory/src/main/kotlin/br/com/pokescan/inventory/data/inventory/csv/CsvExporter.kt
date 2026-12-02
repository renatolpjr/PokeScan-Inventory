package br.com.pokescan.inventory.data.inventory.csv

import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.PriceFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets

data class CsvCardRowInput(
    val sku: String,
    val tcgdexId: String,
    val stock: Int,
    val language: String = "Português",
    val condition: String,
    val cardVersion: String,
    val name: String? = null,
    val expansion: String? = null,
    val cardNumber: String? = null,
    val rarity: String? = null,
    val price: Double? = null,
    val comparePrice: Double? = null,
    val costPrice: Double? = null,
)

class CsvExporter {

    fun export(rows: List<CsvCardRowInput>, settings: ExportSettings): ByteArray {
        val builder = StringBuilder()
        builder.append(HEADERS.joinToString(",")).append("\r\n")

        rows.forEach { row ->
            val line = buildColumns(row, settings).joinToString(",") { escapeCsv(it) }
            builder.append(line).append("\r\n")
        }

        val bytes = builder.toString().toByteArray(StandardCharsets.UTF_8)
        return if (settings.csvIncludeBom) {
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + bytes
        } else {
            bytes
        }
    }

    private fun buildColumns(row: CsvCardRowInput, settings: ExportSettings): List<String> {
        val complete = settings.csvMode == CsvMode.COMPLETO
        return listOf(
            "",
            row.sku.uppercase(),
            "",
            if (complete) row.name.orEmpty() else "",
            "",
            "SINGLE_CARD",
            "",
            settings.status.name,
            formatPrice(row.price, settings.priceFormat),
            formatPrice(row.comparePrice, settings.priceFormat),
            formatPrice(row.costPrice, settings.priceFormat),
            row.stock.toString(),
            settings.stockMin.toString(),
            row.language,
            "",
            if (complete) row.expansion.orEmpty() else "",
            if (complete) row.rarity.orEmpty() else "",
            "",
            if (complete) row.cardNumber.orEmpty() else "",
            row.condition,
            row.cardVersion,
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            row.tcgdexId.uppercase(),
        )
    }

    private fun formatPrice(value: Double?, format: PriceFormat): String {
        if (value == null) return ""
        val normalized = BigDecimal(value).setScale(2, RoundingMode.HALF_UP).toPlainString()
        return when (format) {
            PriceFormat.BR -> normalized.replace('.', ',')
            PriceFormat.US -> normalized
        }
    }

    private fun escapeCsv(raw: String): String {
        val value = neutralizeFormula(raw)
        val escaped = value.replace("\"", "\"\"")
        val needsQuotes = escaped.contains(',') || escaped.contains('"') || escaped.contains('\n') || escaped.contains('\r')
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    /**
     * Planilhas executam células que começam com = + - @ (ou tab/CR) como fórmula.
     * Nomes vêm do OCR/IA, então textos assim recebem um apóstrofo na frente.
     * Números (ex.: "-5", "12,50") não são alterados.
     */
    private fun neutralizeFormula(value: String): String {
        if (value.isEmpty() || value[0] !in FORMULA_PREFIXES) return value
        val looksNumeric = value.replace(',', '.').toDoubleOrNull() != null
        return if (looksNumeric) value else "'$value"
    }

    companion object {
        private val FORMULA_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')
        val HEADERS = listOf(
            "id", "sku", "slug", "name", "description", "productType", "subType", "status", "price",
            "comparePrice", "costPrice", "stock", "stockMin", "language", "brand", "expansion", "rarity",
            "edition", "cardNumber", "condition", "cardVersion", "weight", "height", "width", "length",
            "ncm", "seoTitle", "metaDescription", "isHighlighted", "isFeatured", "isBestSeller", "isNewRelease",
            "gameId", "categoryId", "collectionId", "tcgdex_id",
        )
    }
}
