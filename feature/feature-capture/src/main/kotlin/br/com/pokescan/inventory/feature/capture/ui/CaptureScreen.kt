package br.com.pokescan.inventory.feature.capture.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.pokescan.inventory.feature.capture.burst.BurstCaptureDebouncer
import br.com.pokescan.inventory.feature.capture.camera.CameraCaptureController
import br.com.pokescan.inventory.feature.capture.camera.LuminanceStabilityDetector
import br.com.pokescan.inventory.feature.capture.overlay.OverlayFrameCalculator
import br.com.pokescan.inventory.feature.capture.saf.DocumentTreeImageCollector
import kotlinx.coroutines.launch

@Composable
fun CaptureRoute(
    modifier: Modifier = Modifier,
    viewModel: CaptureViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val detector = remember { LuminanceStabilityDetector() }
    val debouncer = remember(state.burstIntervalMs) { BurstCaptureDebouncer(state.burstIntervalMs) }
    val cameraController = remember { CameraCaptureController(context, lifecycleOwner) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
    }

    val multiPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(state.pickerLimit),
    ) { uris ->
        viewModel.onGallerySelected(uris.map(Uri::toString))
    }

    val singlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        viewModel.onGallerySelected(uri?.let { listOf(it.toString()) } ?: emptyList())
    }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            val collector = DocumentTreeImageCollector(context)
            scope.launch {
                val files = collector.collect(uri) { current, total ->
                    viewModel.onFolderScanProgress(current, total)
                }
                viewModel.onFolderSelected(files)
            }
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            CameraPreview(
                enabled = state.cameraPermissionGranted,
                controller = cameraController,
                onLuminance = { luma ->
                    val stable = detector.update(luma)
                    if (state.burstEnabled && debouncer.shouldCapture(System.currentTimeMillis(), stable)) {
                        scope.launch {
                            val batchId = viewModel.obtainOrCreateCameraBatchId()
                            val uri = cameraController.capture(batchId)
                            if (uri.isNotBlank()) viewModel.onCapturedFromCamera(batchId, uri)
                        }
                    }
                },
            )
            CaptureOverlay(Modifier.fillMaxSize())
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Disparo contínuo", color = Color.White)
            Switch(checked = state.burstEnabled, onCheckedChange = viewModel::setBurstEnabled)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    scope.launch {
                        val batchId = viewModel.obtainOrCreateCameraBatchId()
                        val uri = cameraController.capture(batchId)
                        if (uri.isNotBlank()) viewModel.onCapturedFromCamera(batchId, uri)
                    }
                },
                enabled = state.cameraPermissionGranted,
                modifier = Modifier.weight(1f),
            ) { Text("Capturar") }

            Button(
                onClick = {
                    multiPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.weight(1f),
            ) { Text("Galeria") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    singlePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.weight(1f),
            ) { Text("1 imagem") }

            Button(
                onClick = { folderLauncher.launch(null) },
                modifier = Modifier.weight(1f),
            ) { Text("Pasta (SAF)") }
        }

        if (state.statusMessage.isNotBlank()) {
            Text(text = state.statusMessage, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        if (state.scanProgress.isNotBlank()) {
            Text(text = state.scanProgress, color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
        state.batchProgress?.let { progress ->
            Text(
                text = "Fila: ${progress.done}/${progress.total} concluídos • falhas ${progress.failed} • estado ${progress.workerState}",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun CameraPreview(
    enabled: Boolean,
    controller: CameraCaptureController,
    onLuminance: (Double) -> Unit,
) {
    val context = LocalContext.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            PreviewView(context).also {
                if (enabled) controller.bind(it, onLuminance)
            }
        },
        update = {
            if (enabled) controller.bind(it, onLuminance)
        },
    )
}

@Composable
private fun CaptureOverlay(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val topInset = with(density) { insets.getTop(density).toDp().value }
    val bottomInset = with(density) { insets.getBottom(density).toDp().value }
    val calculator = remember { OverlayFrameCalculator() }

    BoxWithConstraints(modifier = modifier) {
        val frame = calculator.calculate(
            screenWidthDp = maxWidth.value,
            screenHeightDp = maxHeight.value,
            insetTopDp = topInset,
            insetBottomDp = bottomInset,
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = frame.leftDp.dp.toPx()
            val top = frame.topDp.dp.toPx()
            val width = frame.widthDp.dp.toPx()
            val height = frame.heightDp.dp.toPx()

            drawRect(color = Color(0x88000000))
            drawRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(width, height),
                blendMode = androidx.compose.ui.graphics.BlendMode.Clear,
            )

            val guideColor = Color(0xFFE6FF6A)
            val corner = width * 0.08f
            val stroke = 4.dp.toPx()
            // canto superior esquerdo
            drawLine(guideColor, Offset(left, top), Offset(left + corner, top), stroke)
            drawLine(guideColor, Offset(left, top), Offset(left, top + corner), stroke)
            // superior direito
            drawLine(guideColor, Offset(left + width - corner, top), Offset(left + width, top), stroke)
            drawLine(guideColor, Offset(left + width, top), Offset(left + width, top + corner), stroke)
            // inferior esquerdo
            drawLine(guideColor, Offset(left, top + height - corner), Offset(left, top + height), stroke)
            drawLine(guideColor, Offset(left, top + height), Offset(left + corner, top + height), stroke)
            // inferior direito
            drawLine(guideColor, Offset(left + width - corner, top + height), Offset(left + width, top + height), stroke)
            drawLine(guideColor, Offset(left + width, top + height - corner), Offset(left + width, top + height), stroke)

            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
            )
        }

        Text(
            text = "Centralize a carta na moldura 63×88",
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 20.dp),
        )
    }
}
