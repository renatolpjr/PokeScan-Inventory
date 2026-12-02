package br.com.pokescan.inventory.vision.fallback

import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.recognition.RecognitionPrivacyPolicy
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class DataStoreRecognitionPrivacyPolicy @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
) : RecognitionPrivacyPolicy {
    override suspend fun canSendLowConfidenceImages(): Boolean {
        val settings = settingsDataStore.recognitionSettings.first()
        return settings.lowConfidenceFallbackEnabled && settings.lowConfidenceFallbackConsent
    }
}
