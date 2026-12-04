package br.com.pokescan.inventory.feature.capture.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BurstMode
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import br.com.pokescan.inventory.feature.capture.camera.CameraCaptureController
import br.com.pokescan.inventory.feature.capture.camera.BurstCaptureGate
import br.com.pokescan.inventory.feature.capture.camera.CardPresenceDetector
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

    val presenceDetector = remember { CardPresenceDetector() }
    val burstGate = remember { BurstCaptureGate(minIntervalMs = state.burstIntervalMs) }
    val cameraController = remember { CameraCaptureController(context) }
    val previewView = remember { PreviewView(context) }
    // O callback dos quadros vive enquanto a câmera estiver ligada: lê o estado mais recente.
    val burstEnabled by rememberUpdatedState(state.burstEnabled)
    var cardDetected by remember { mutableStateOf(false) }

    // Feedback de captura: piscada branca curta + vibração leve (sem custo na câmera).
    val flash = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current

    DisposableEffect(cameraController) {
        onDispose { cameraController.release() }
    }

    fun captureOnce() {
        scope.launch {
            val batchId = viewModel.obtainOrCreateCameraBatchId()
            cameraController.capture(batchId)
                .onSuccess { uri ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    launch {
                        flash.snapTo(0.65f)
                        flash.animateTo(0f, tween(durationMillis = 180))
                    }
                    viewModel.onCapturedFromCamera(batchId, uri)
                }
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
            cameraController.bind(lifecycleOwner, previewView) { frame ->
                val presence = presenceDetector.analyze(frame)
                if (presence.cardPresent != cardDetected) cardDetected = presence.cardPresent
                if (!burstEnabled) {
                    burstGate.reset()
                } else if (burstGate.onFrame(presence, System.currentTimeMillis())) {
                    // Disparo contínuo: só com carta na moldura, parada, e uma foto por carta.
                    captureOnce()
                }
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            viewModel.onCaptureFailed(error)
        }
    }

    // A câmera fica sempre no escuro: o tema escuro do app vale para esta tela em qualquer modo,
    // e os ícones da barra de status ficam claros sobre o preto.
    LightStatusBarIcons()
    PokeScanTheme(darkTheme = true) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = Spacing.m, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(Color(0xFF101014)),
            ) {
                if (state.cameraPermissionGranted) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView })
                    CaptureOverlay(
                        cardDetected = cardDetected,
                        burstEnabled = state.burstEnabled,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = flash.value }
                            .background(Color.White),
                    )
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

            CaptureStatusPanel(state)

            CaptureControls(
                cameraEnabled = state.cameraPermissionGranted,
                burstEnabled = state.burstEnabled,
                onCapture = ::captureOnce,
                onGallery = {
                    multiPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onSingleImage = {
                    singlePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onFolder = { folderLauncher.launch(null) },
                onBurstChange = viewModel::setBurstEnabled,
            )
        }
    }
}

/** Mensagens e progresso da fila, num painel discreto que só aparece quando há o que mostrar. */
@Composable
private fun CaptureStatusPanel(state: CaptureUiState) {
    val visible = state.statusMessage.isNotBlank() || state.scanProgress.isNotBlank() || state.batchProgress != null
    AnimatedVisibility(visible = visible, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (state.statusMessage.isNotBlank()) {
                    Text(text = state.statusMessage, style = MaterialTheme.typography.bodyMedium)
                }
                if (state.scanProgress.isNotBlank()) {
                    Text(
                        text = state.scanProgress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.batchProgress?.let { progress ->
                    Text(
                        text = "Fila: ${progress.done}/${progress.total} concluídos • falhas ${progress.failed} • estado ${progress.workerState}",
                        style = MaterialTheme.typography.bodySmall.tabular,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (progress.total > 0) {
                        val fraction by animateFloatAsState(
                            targetValue = (progress.done + progress.failed).toFloat() / progress.total,
                            label = "progresso-fila",
                        )
                        LinearProgressIndicator(
                            progress = { fraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Spacing.xs),
                        )
                    }
                }
            }
        }
    }
}

/** Barra de comandos: o obturador no centro, as fontes de imagem e o disparo contínuo nas laterais. */
@Composable
private fun CaptureControls(
    cameraEnabled: Boolean,
    burstEnabled: Boolean,
    onCapture: () -> Unit,
    onGallery: () -> Unit,
    onSingleImage: () -> Unit,
    onFolder: () -> Unit,
    onBurstChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.xs),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(icon = Icons.Outlined.PhotoLibrary, label = "Galeria", onClick = onGallery)
        ControlButton(icon = Icons.Outlined.Image, label = "1 imagem", onClick = onSingleImage)
        ShutterButton(enabled = cameraEnabled, onClick = onCapture)
        ControlButton(icon = Icons.Outlined.Folder, label = "Pasta (SAF)", onClick = onFolder)
        BurstToggle(checked = burstEnabled, onCheckedChange = onBurstChange)
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    ControlButtonLayout(icon, label, selected = false, action = Modifier.clickable(role = Role.Button, onClick = onClick))
}

/** Ícone num círculo translúcido + rótulo; [action] é o modificador de clique/alternância. */
@Composable
private fun ControlButtonLayout(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    action: Modifier,
) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
        label = "fundo-botao",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
        label = "icone-botao",
    )
    Column(
        modifier = Modifier
            .width(64.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(action)
            .padding(vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
        )
    }
}

/** Disparo contínuo: mesmo visual dos outros botões, com estado de liga/desliga para acessibilidade. */
@Composable
private fun BurstToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ControlButtonLayout(
        icon = Icons.Outlined.BurstMode,
        label = "Contínuo",
        selected = checked,
        action = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { contentDescription = "Disparo contínuo" },
    )
}

/** Obturador: anel branco com miolo que "afunda" ao toque. */
@Composable
private fun ShutterButton(enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, label = "obturador")
    Box(
        modifier = Modifier
            .size(76.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .border(4.dp, Color.White, CircleShape)
            .padding(8.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Capturar" },
    )
}

/** Ícones claros na barra de status enquanto a Captura (fundo preto) estiver na tela. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val anterior = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (anterior != null) controller.isAppearanceLightStatusBars = anterior }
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
        modifier = modifier.padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.CameraAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = "A câmera é usada para fotografar as cartas. As imagens ficam no aparelho.",
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRequest) { Text("Permitir câmera") }
        if (denied) {
            Text(
                text = "Se a permissão foi negada definitivamente, ative-a nas configurações do app.",
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            FilledTonalButton(onClick = onOpenSettings) { Text("Abrir configurações") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureOverlay(cardDetected: Boolean, burstEnabled: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    // Só os insets ainda não consumidos: o Scaffold da navegação já aplicou as barras do sistema.
    var consumed by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val insets = WindowInsets.safeDrawing.exclude(consumed)
    val topInset = with(density) { insets.getTop(density).toDp().value }
    val bottomInset = with(density) { insets.getBottom(density).toDp().value }
    val calculator = remember { OverlayFrameCalculator() }

    // Verde quando há carta na moldura; branco enquanto aguarda (transição suave entre os dois).
    val guideColor by animateColorAsState(
        targetValue = if (cardDetected) Color(0xFF7CE495) else Color.White,
        animationSpec = tween(durationMillis = 220),
        label = "cor-moldura",
    )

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

            val corner = width * 0.08f
            val stroke = 3.dp.toPx()
            // canto superior esquerdo
            drawLine(guideColor, Offset(left, top), Offset(left + corner, top), stroke, cap = StrokeCap.Round)
            drawLine(guideColor, Offset(left, top), Offset(left, top + corner), stroke, cap = StrokeCap.Round)
            // superior direito
            drawLine(guideColor, Offset(left + width - corner, top), Offset(left + width, top), stroke, cap = StrokeCap.Round)
            drawLine(guideColor, Offset(left + width, top), Offset(left + width, top + corner), stroke, cap = StrokeCap.Round)
            // inferior esquerdo
            drawLine(guideColor, Offset(left, top + height - corner), Offset(left, top + height), stroke, cap = StrokeCap.Round)
            drawLine(guideColor, Offset(left, top + height), Offset(left + corner, top + height), stroke, cap = StrokeCap.Round)
            // inferior direito
            drawLine(guideColor, Offset(left + width - corner, top + height), Offset(left + width, top + height), stroke, cap = StrokeCap.Round)
            drawLine(guideColor, Offset(left + width, top + height - corner), Offset(left + width, top + height), stroke, cap = StrokeCap.Round)

            // Contorno fino da moldura, entre os cantos.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // Dica no topo: com o disparo contínuo ligado, mostra se a carta foi detectada.
        Surface(
            color = Color.Black.copy(alpha = 0.55f),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = Spacing.l),
        ) {
            AnimatedContent(
                targetState = when {
                    !burstEnabled -> "Centralize a carta na moldura 63×88"
                    cardDetected -> "Carta detectada — segure parado"
                    else -> "Aguardando uma carta na moldura"
                },
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(160)) },
                label = "dica-captura",
            ) { dica ->
                Text(
                    text = dica,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                )
            }
        }
    }
}
