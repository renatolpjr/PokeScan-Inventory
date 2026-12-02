package br.com.pokescan.inventory.feature.capture.model

import br.com.pokescan.inventory.core.model.SourceType

data class OverlayFrame(
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float,
)

data class CapturedItemDraft(
    val uri: String,
    val sourceType: SourceType,
)
