package br.com.pokescan.inventory.data.inventory.repository

import android.content.Context
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.data.inventory.csv.CsvCardRowInput
import br.com.pokescan.inventory.data.inventory.csv.CsvExporter
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

class DefaultSettingsRepository @Inject constructor(
    private val inventoryRepository: InventoryRepository,
    private val settingsDataStore: SettingsDataStore,
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private val exporter = CsvExporter()

    override fun observeRecognitionSettings() = settingsDataStore.recognitionSettings

    override suspend fun updateRecognitionSettings(settings: br.com.pokescan.inventory.core.model.RecognitionSettings) {
        settingsDataStore.updateRecognitionSettings(settings)
    }

    override suspend fun exportInventoryCsv(): Result<String> {
        return runCatching {
            val items = inventoryRepository.listItemsSnapshot()
            val exportSettings = settingsDataStore.exportSettings.first()
            val bytes = exporter.export(items.map { it.toCsvInput() }, exportSettings)
            val path = buildOutputPath()
            File(path).apply {
                parentFile?.mkdirs()
                writeBytes(bytes)
            }
            path
        }
    }

    private fun buildOutputPath(): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale("pt", "BR"))
        val filename = "pokescan_export_${formatter.format(Date())}.csv"
        return File(context.filesDir, "exports/$filename").absolutePath
    }

    private fun br.com.pokescan.inventory.core.model.ScannedCardItem.toCsvInput(): CsvCardRowInput {
        return CsvCardRowInput(
            sku = sku,
            tcgdexId = tcgdexId,
            stock = stock,
            language = language,
            condition = condition.name,
            cardVersion = cardVersion.name,
            name = name,
            expansion = expansion,
            cardNumber = cardNumber,
            rarity = rarity,
            price = price,
            comparePrice = null,
            costPrice = costPrice,
        )
    }
}
