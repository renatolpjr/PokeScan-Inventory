package br.com.pokescan.inventory.data.inventory.repository

import kotlinx.coroutines.CoroutineDispatcher
import br.com.pokescan.inventory.domain.inventory.naming.ItemNames
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.Dispatcher
import android.content.Context
import android.net.Uri
import br.com.pokescan.inventory.core.common.runCatchingCancellable
import kotlinx.coroutines.withContext
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.data.inventory.csv.CsvCardRowInput
import br.com.pokescan.inventory.data.inventory.csv.CsvExporter
import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import br.com.pokescan.inventory.core.model.MarketPriceField
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import javax.inject.Inject

class DefaultSettingsRepository @Inject constructor(
    private val inventoryRepository: InventoryRepository,
    private val settingsDataStore: SettingsDataStore,
    private val marketPriceRepository: MarketPriceRepository,
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : SettingsRepository {

    private val exporter = CsvExporter()

    override fun observeRecognitionSettings() = settingsDataStore.recognitionSettings

    override suspend fun updateRecognitionSettings(settings: br.com.pokescan.inventory.core.model.RecognitionSettings) {
        settingsDataStore.updateRecognitionSettings(settings)
    }

    override suspend fun setAutoApproveThreshold(value: Int) {
        settingsDataStore.setAutoApproveThreshold(value)
    }

    override suspend fun exportInventoryCsv(destinationUri: String): Result<String> = withContext(ioDispatcher) {
        runCatchingCancellable {
            val items = inventoryRepository.listItemsSnapshot()
            val exportSettings = settingsDataStore.exportSettings.first()
            val prices = marketPriceRepository.observePrices().first()
            val identities = HashMap<String, CardIdentity?>()
            var semPreco = 0
            val rows = items.map { item ->
                val market = prices[MarketPrice.key(item.tcgdexId, item.languageCode)]
                val price = item.price ?: market?.pick(exportSettings.csvMarketPrice)
                if (price == null) semPreco++
                val identity = identities.getOrPut("${item.tcgdexId}|${item.languageCode}") {
                    runCatching { inventoryRepository.cardIdentity(item.tcgdexId, item.languageCode) }.getOrNull()
                }
                item.toCsvInput(price, identity)
            }
            val bytes = exporter.export(rows, exportSettings)
            val uri = Uri.parse(destinationUri)
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Não foi possível abrir o destino para escrita")
            stream.use { it.write(bytes) }
            logger.log(
                LogLevel.INFO,
                LogType.EXPORTACAO,
                "CSV exportado",
                "${items.size} cartas exportadas" + if (semPreco > 0) " ($semPreco sem preço)" else "",
                detail = "Modo ${exportSettings.csvMode.name}, ${exportSettings.csvEncoding.name}, " +
                    "separador '${exportSettings.csvSeparator.char}', destino $destinationUri",
            )
            "${items.size} cartas exportadas"
        }.onFailure { erro ->
            logger.log(LogLevel.ERRO, LogType.EXPORTACAO, "Falha ao exportar CSV", erro.message ?: erro.javaClass.simpleName)
        }
    }

    override fun observeExportSettings(): Flow<ExportSettings> = settingsDataStore.exportSettings

    override suspend fun updateExportSettings(transform: (ExportSettings) -> ExportSettings) {
        settingsDataStore.updateExportSettings(transform(settingsDataStore.exportSettings.first()))
    }

    override fun observeCsvMarketPrice(): Flow<MarketPriceField> =
        settingsDataStore.exportSettings.map { it.csvMarketPrice }

    override suspend fun setCsvMarketPrice(value: MarketPriceField) {
        settingsDataStore.setCsvMarketPrice(value)
    }

    override fun observePriceMaxAgeHours(): Flow<Int> = settingsDataStore.priceMaxAgeHours

    override suspend fun setPriceMaxAgeHours(hours: Int) {
        settingsDataStore.setPriceMaxAgeHours(hours)
    }

    override fun observeOrganizePhotosBySku(): Flow<Boolean> = settingsDataStore.organizePhotosBySku

    override suspend fun setOrganizePhotosBySku(enabled: Boolean) {
        settingsDataStore.setOrganizePhotosBySku(enabled)
    }

    private fun MarketPrice.pick(field: MarketPriceField): Double? = when (field) {
        MarketPriceField.NONE -> null
        MarketPriceField.MIN -> min
        MarketPriceField.AVG -> avg
        MarketPriceField.MAX -> max
    }

}

/** Linha do CSV de um item (fora da classe para o teste). */
internal fun br.com.pokescan.inventory.core.model.ScannedCardItem.toCsvInput(
    price: Double?,
    identity: CardIdentity?,
): CsvCardRowInput {
    return CsvCardRowInput(
        sku = sku,
        tcgdexId = tcgdexId,
        stock = stock,
        language = language,
        condition = condition.name,
        cardVersion = cardVersion.name,
        // Coluna name: "Excadrill (079/071)" (nome + numeração completa).
        name = ItemNames.displayName(name, identity?.fullNumber ?: cardNumber),
        expansion = identity?.setName ?: expansion,
        cardNumber = identity?.fullNumber ?: cardNumber,
        edition = identity?.setCode,
        rarity = rarity,
        price = price,
        comparePrice = null,
        costPrice = costPrice,
        originalName = originalName,
    )
}

