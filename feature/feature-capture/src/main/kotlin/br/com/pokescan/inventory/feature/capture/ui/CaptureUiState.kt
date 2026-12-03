package br.com.pokescan.inventory.feature.capture.ui

import br.com.pokescan.inventory.domain.inventory.BatchProgress

data class CaptureUiState(
    val cameraPermissionGranted: Boolean = false,
    /** Desligado por padrão: ligado, só dispara com uma carta parada na moldura. */
    val burstEnabled: Boolean = false,
    val burstIntervalMs: Long = 1200L,
    val activeBatchId: String? = null,
    val lastCapturedUri: String? = null,
    val statusMessage: String = "",
    val pickerLimit: Int = 50,
    val scanProgress: String = "",
    val batchProgress: BatchProgress? = null,
)
