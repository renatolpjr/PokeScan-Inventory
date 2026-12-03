package br.com.pokescan.inventory.vision.fallback

import br.com.pokescan.inventory.domain.recognition.VisionFallbackProvider
import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import javax.inject.Inject

class NoOpVisionFallbackProvider @Inject constructor() : VisionFallbackProvider {
    override val id: String = "noop"

    override suspend fun isConfigured(): Boolean = false

    override suspend fun refine(
        croppedCardImage: ByteArray,
        hint: OcrFields,
        currentCandidates: List<CatalogCardCandidate>,
    ): FallbackSuggestion? = null
}
