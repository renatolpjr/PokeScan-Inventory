package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.MarketPriceField
import br.com.pokescan.inventory.core.model.RecognitionSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

interface SettingsRepository {
    fun observeRecognitionSettings(): Flow<RecognitionSettings>
    suspend fun updateRecognitionSettings(settings: RecognitionSettings)
    /** Confiança mínima (%) para aprovar sozinha. */
    suspend fun setAutoApproveThreshold(value: Int) = Unit
    /** Escreve o CSV no destino escolhido pelo usuário (URI do SAF). Retorna o nome exibível. */
    suspend fun exportInventoryCsv(destinationUri: String): Result<String>

    /** Preço do MYP Cards usado na coluna `price` do CSV quando o item não tem preço manual. */
    fun observeCsvMarketPrice(): Flow<MarketPriceField> = flowOf(MarketPriceField.AVG)
    suspend fun setCsvMarketPrice(value: MarketPriceField) = Unit

    /** Opções do CSV (modo, codificação, separador...). */
    fun observeExportSettings(): Flow<ExportSettings> = flowOf(ExportSettings())
    suspend fun updateExportSettings(transform: (ExportSettings) -> ExportSettings) = Unit

    /** Validade dos preços do MYP Cards em horas (12, 24 ou 168). */
    fun observePriceMaxAgeHours(): Flow<Int> = flowOf(24)
    suspend fun setPriceMaxAgeHours(hours: Int) = Unit

    /** Fotos reconhecidas vão para Imagens/PokeScan/<lote>/<SKU>.jpg (padrão: ligada). */
    fun observeOrganizePhotosBySku(): Flow<Boolean> = flowOf(true)
    suspend fun setOrganizePhotosBySku(enabled: Boolean) = Unit
}

class ObserveRecognitionSettingsUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    fun execute(): Flow<RecognitionSettings> = repository.observeRecognitionSettings()
}

class UpdateRecognitionSettingsUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    suspend fun execute(enableFallback: Boolean, enableConsent: Boolean) {
        val normalizedConsent = enableFallback && enableConsent
        repository.updateRecognitionSettings(
            RecognitionSettings(
                lowConfidenceFallbackEnabled = enableFallback,
                lowConfidenceFallbackConsent = normalizedConsent,
            ),
        )
    }

    suspend fun setAutoApproveThreshold(value: Int) {
        repository.setAutoApproveThreshold(RecognitionSettings.clampThreshold(value))
    }
}

/**
 * Gerencia a API key opcional do fallback generativo.
 * A chave nunca é exposta de volta para a UI: apenas se existe ou não.
 */
interface FallbackApiKeyRepository {
    fun observeHasKey(): Flow<Boolean>
    suspend fun saveKey(apiKey: String)
    suspend fun clearKey()
}

class ManageFallbackApiKeyUseCase @Inject constructor(
    private val repository: FallbackApiKeyRepository,
) {
    fun observeHasKey(): Flow<Boolean> = repository.observeHasKey()

    suspend fun save(apiKey: String): Result<Unit> {
        val normalized = apiKey.trim()
        if (normalized.isBlank()) return Result.failure(IllegalArgumentException("API key vazia"))
        return runCatching { repository.saveKey(normalized) }
    }

    suspend fun clear(): Result<Unit> = runCatching { repository.clearKey() }
}

class ExportInventoryCsvUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    suspend fun execute(destinationUri: String): Result<String> = repository.exportInventoryCsv(destinationUri)

    /** Nome sugerido para o arquivo no seletor do sistema. */
    fun suggestedFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
        return "pokescan_export_${formatter.format(java.util.Date(nowMillis))}.csv"
    }
}
