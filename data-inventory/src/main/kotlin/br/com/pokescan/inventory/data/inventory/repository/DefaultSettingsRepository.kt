package br.com.pokescan.inventory.data.inventory.repository

import android.content.Context
import android.net.Uri
import br.com.pokescan.inventory.core.common.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.data.inventory.csv.CsvCardRowInput
import br.com.pokescan.inventory.data.inventory.csv.CsvExporter
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

    override suspend fun exportInventoryCsv(destinationUri: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val items = inventoryRepository.listItemsSnapshot()
            val exportSettings = settingsDataStore.exportSettings.first()
            val bytes = exporter.export(items.map { it.toCsvInput() }, exportSettings)
            val uri = Uri.parse(destinationUri)
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Não foi possível abrir o destino para escrita")
            stream.use { it.write(bytes) }
            "${items.size} cartas exportadas"
        }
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
