package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.RecognitionSettings
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

interface SettingsRepository {
    fun observeRecognitionSettings(): Flow<RecognitionSettings>
    suspend fun updateRecognitionSettings(settings: RecognitionSettings)
    suspend fun exportInventoryCsv(): Result<String>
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
}

class ExportInventoryCsvUseCase @Inject constructor(
    private val repository: SettingsRepository,
) {
    suspend fun execute(): Result<String> = repository.exportInventoryCsv()
}
