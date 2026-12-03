package br.com.pokescan.inventory.vision.opencv

import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath

internal object OpenCvPreprocessDecision {
    fun choosePath(opencvReady: Boolean, hasWarp: Boolean): PreprocessPath {
        return if (opencvReady && hasWarp) {
            PreprocessPath.PERSPECTIVE_WARP
        } else {
            PreprocessPath.CENTER_CROP_FALLBACK
        }
    }
}
