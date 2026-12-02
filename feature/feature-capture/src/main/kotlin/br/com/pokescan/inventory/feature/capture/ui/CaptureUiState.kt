package br.com.pokescan.inventory.feature.capture.ui

import br.com.pokescan.inventory.domain.inventory.BatchProgress

data class CaptureUiState(
    val cameraPermissionGranted: Boolean = false,
    val burstEnabled: Boolean = true,
    val burstIntervalMs: Long = 1200L,
    val activeBatchId: String? = null,
    val lastCapturedUri: String? = null,
    val statusMessage: String = "",
    val pickerLimit: Int = 50,
    val scanProgress: String = "",
    val batchProgress: BatchProgress? = null,
)
