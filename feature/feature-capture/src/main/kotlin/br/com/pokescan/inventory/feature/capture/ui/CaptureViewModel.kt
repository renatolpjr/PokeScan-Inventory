package br.com.pokescan.inventory.feature.capture.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.SourceType
import br.com.pokescan.inventory.domain.inventory.AppendEntriesToBatchUseCase
import br.com.pokescan.inventory.domain.inventory.BatchNaming
import br.com.pokescan.inventory.domain.inventory.EnqueueBatchUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveBatchProgressUseCase
import br.com.pokescan.inventory.feature.capture.camera.CaptureBusyException
import br.com.pokescan.inventory.feature.capture.saf.DocumentTreeImageCollector
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class CaptureViewModel @Inject constructor(
    private val enqueueBatchUseCase: EnqueueBatchUseCase,
    private val appendEntriesToBatchUseCase: AppendEntriesToBatchUseCase,
    private val observeBatchProgressUseCase: ObserveBatchProgressUseCase,
    private val documentTreeImageCollector: DocumentTreeImageCollector,
) : ViewModel() {

    /** Evita criar dois lotes quando disparo contínuo e botão capturam ao mesmo tempo. */
    private val cameraBatchMutex = Mutex()
    private var folderScanJob: Job? = null

    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    private var progressJob: Job? = null

    fun onCameraPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                cameraPermissionGranted = granted,
                statusMessage = if (granted) "Permissão de câmera concedida" else "Permissão de câmera negada",
            )
        }
    }

    fun setBurstEnabled(enabled: Boolean) {
        _uiState.update { it.copy(burstEnabled = enabled) }
    }

    suspend fun obtainOrCreateCameraBatchId(): String = cameraBatchMutex.withLock {
        val current = _uiState.value.activeBatchId
        if (current != null) return@withLock current

        val batchId = enqueueBatchUseCase.execute(
            batchName = BatchNaming.defaultName(SourceType.CAMERA),
            sourceType = SourceType.CAMERA,
            uris = emptyList(),
        )
        _uiState.update {
            it.copy(
                activeBatchId = batchId,
                statusMessage = "Lote de câmera iniciado",
            )
        }
        observeBatchProgress(batchId)
        batchId
    }

    fun onCaptureFailed(error: Throwable) {
        if (error is CaptureBusyException) return
        _uiState.update {
            it.copy(statusMessage = "Falha ao capturar: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    /** Varredura SAF no escopo do ViewModel (sobrevive à navegação) e fora da main thread. */
    fun onFolderPicked(treeUri: Uri) {
        if (!documentTreeImageCollector.persistReadPermission(treeUri)) {
            _uiState.update { it.copy(statusMessage = "Sem permissão para ler a pasta selecionada") }
            return
        }
        folderScanJob?.cancel()
        folderScanJob = viewModelScope.launch {
            val files = runCatching {
                documentTreeImageCollector.collect(treeUri) { current, total ->
                    onFolderScanProgress(current, total)
                }
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                _uiState.update { it.copy(statusMessage = "Falha ao ler a pasta: ${error.message.orEmpty()}") }
                return@launch
            }
            onFolderSelected(files)
        }
    }

    fun onCapturedFromCamera(batchId: String, uri: String) {
        viewModelScope.launch {
            appendEntriesToBatchUseCase.execute(batchId, listOf(uri))
            _uiState.update {
                it.copy(
                    activeBatchId = batchId,
                    lastCapturedUri = uri,
                    statusMessage = "Imagem capturada e enfileirada",
                )
            }
            observeBatchProgress(batchId)
        }
    }

    fun onGallerySelected(uris: List<String>) {
        if (uris.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Nenhuma imagem foi selecionada") }
            return
        }
        viewModelScope.launch {
            val batchId = enqueueBatchUseCase.execute(
                batchName = BatchNaming.defaultName(SourceType.GALLERY),
                sourceType = SourceType.GALLERY,
                uris = uris,
            )
            _uiState.update {
                it.copy(
                    activeBatchId = batchId,
                    statusMessage = "${uris.size} imagens da galeria enfileiradas",
                )
            }
            observeBatchProgress(batchId)
        }
    }

    fun onFolderSelected(uris: List<String>) {
        if (uris.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Nenhuma imagem válida encontrada na pasta") }
            return
        }
        viewModelScope.launch {
            val batchId = enqueueBatchUseCase.execute(
                batchName = BatchNaming.defaultName(SourceType.FOLDER),
                sourceType = SourceType.FOLDER,
                uris = uris,
            )
            _uiState.update {
                it.copy(
                    activeBatchId = batchId,
                    statusMessage = "${uris.size} imagens da pasta enfileiradas",
                )
            }
            observeBatchProgress(batchId)
        }
    }

    fun onFolderScanProgress(current: Int, total: Int) {
        _uiState.update {
            it.copy(scanProgress = "Varredura da pasta: $current/$total")
        }
    }

    private fun observeBatchProgress(batchId: String) {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            observeBatchProgressUseCase.execute(batchId).collect { progress ->
                _uiState.update { state ->
                    state.copy(batchProgress = progress)
                }
            }
        }
    }
}
