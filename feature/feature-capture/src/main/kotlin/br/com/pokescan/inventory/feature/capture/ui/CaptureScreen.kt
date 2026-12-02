package br.com.pokescan.inventory.feature.capture.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.pokescan.inventory.feature.capture.burst.BurstCaptureDebouncer
import br.com.pokescan.inventory.feature.capture.camera.CameraCaptureController
import br.com.pokescan.inventory.feature.capture.camera.LuminanceStabilityDetector
import br.com.pokescan.inventory.feature.capture.overlay.OverlayFrameCalculator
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
    val cameraController = remember { CameraCaptureController(context) }
    val previewView = remember { PreviewView(context) }
    // O callback de luminância vive enquanto a câmera estiver ligada: lê o estado mais recente.
    val burstEnabled by rememberUpdatedState(state.burstEnabled)

    DisposableEffect(cameraController) {
        onDispose { cameraController.release() }
    }

    fun captureOnce() {
        scope.launch {
            val batchId = viewModel.obtainOrCreateCameraBatchId()
            cameraController.capture(batchId)
                .onSuccess { uri -> viewModel.onCapturedFromCamera(batchId, uri) }
                .onFailure(viewModel::onCaptureFailed)
        }
    }

    var cameraPermissionDenied by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
        if (!granted) cameraPermissionDenied = true
        // Android 13+: pedida depois da câmera (dois pedidos simultâneos se anulam).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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
        if (uri != null) viewModel.onFolderPicked(uri)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onCameraPermissionResult(true)
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Bind único por (permissão, lifecycle) — não a cada recomposição.
    LaunchedEffect(state.cameraPermissionGranted, lifecycleOwner) {
        if (!state.cameraPermissionGranted) return@LaunchedEffect
        runCatching {
            cameraController.bind(lifecycleOwner, previewView) { luma ->
                val stable = detector.update(luma)
                if (burstEnabled && debouncer.shouldCapture(System.currentTimeMillis(), stable)) {
                    captureOnce()
                }
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            viewModel.onCaptureFailed(error)
        }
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
            if (state.cameraPermissionGranted) {
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView })
                CaptureOverlay(Modifier.fillMaxSize())
            } else {
                CameraPermissionPrompt(
                    denied = cameraPermissionDenied,
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.toggleable(
                value = state.burstEnabled,
                role = Role.Switch,
                onValueChange = viewModel::setBurstEnabled,
            ),
        ) {
            Text("Disparo contínuo", color = Color.White)
            Switch(checked = state.burstEnabled, onCheckedChange = null)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = ::captureOnce,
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
private fun CameraPermissionPrompt(
    denied: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "A câmera é usada para fotografar as cartas. As imagens ficam no aparelho.",
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onRequest) { Text("Permitir câmera") }
        if (denied) {
            Text(
                text = "Se a permissão foi negada definitivamente, ative-a nas configurações do app.",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onOpenSettings) { Text("Abrir configurações") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureOverlay(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    // Só os insets ainda não consumidos: o Scaffold da navegação já aplicou as barras do sistema.
    var consumed by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val insets = WindowInsets.safeDrawing.exclude(consumed)
    val topInset = with(density) { insets.getTop(density).toDp().value }
    val bottomInset = with(density) { insets.getBottom(density).toDp().value }
    val calculator = remember { OverlayFrameCalculator() }

    BoxWithConstraints(modifier = modifier.onConsumedWindowInsetsChanged { consumed = it }) {
        val frame = calculator.calculate(
            screenWidthDp = maxWidth.value,
            screenHeightDp = maxHeight.value,
            insetTopDp = topInset,
            insetBottomDp = bottomInset,
        )

        // Offscreen: o BlendMode.Clear recorta só esta camada (o preview aparece pelo furo).
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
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
