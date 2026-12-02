package br.com.pokescan.inventory.vision.fallback

import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.domain.recognition.VisionFallbackProvider
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import javax.inject.Inject

class GeminiVisionFallbackProvider @Inject constructor(
    private val secretStore: SecretStore,
) : VisionFallbackProvider {

    override val id: String = "gemini_flash"

    override suspend fun isConfigured(): Boolean = !secretStore.read().isNullOrBlank()

    override suspend fun refine(
        croppedCardImage: ByteArray,
        hint: OcrFields,
        currentCandidates: List<CatalogCardCandidate>,
    ): FallbackSuggestion? {
        // Fase 3: interface plugável e proteção LGPD implementadas.
        // A chamada real de rede fica para integração com endpoint multimodal em ambiente produtivo.
        return null
    }
}
