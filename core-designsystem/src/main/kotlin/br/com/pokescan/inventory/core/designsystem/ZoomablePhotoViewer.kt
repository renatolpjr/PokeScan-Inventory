package br.com.pokescan.inventory.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Zoom, arraste e giro de uma foto, sem Compose (testável na JVM).
 *
 * - Zoom de [MIN_SCALE] a [MAX_SCALE]; duplo toque alterna 1× e [DOUBLE_TAP_SCALE] no ponto tocado.
 * - Arraste só com zoom e limitado às bordas: a foto nunca sai da tela.
 * - Giro em passos de 90° (0/90/180/270); girar volta o zoom para 1×.
 */
@Stable
class ZoomablePhotoState {
    var scale by mutableFloatStateOf(MIN_SCALE)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** Quartos de volta acumulados (pode passar de 4 ou ficar negativo: a animação segue o sentido). */
    var quarterTurns by mutableIntStateOf(0)
        private set

    /** Giro atual em graus: 0, 90, 180 ou 270. */
    val rotationDegrees: Int get() = Math.floorMod(quarterTurns, 4) * 90

    val isZoomed: Boolean get() = scale > MIN_SCALE + EPSILON

    /** Pinça/arraste: [zoom] multiplica a escala; [pan] só move com zoom, até as bordas de [container]. */
    fun transform(zoom: Float, pan: Offset, container: Size) {
        scale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        offset = if (isZoomed) clampOffset(offset + pan, container) else Offset.Zero
    }

    /** Duplo toque: ampliado → volta a 1×; senão aproxima [DOUBLE_TAP_SCALE]× no ponto [tap]. */
    fun doubleTap(tap: Offset, container: Size) {
        if (isZoomed) {
            scale = MIN_SCALE
            offset = Offset.Zero
        } else {
            scale = DOUBLE_TAP_SCALE
            val center = Offset(container.width / 2f, container.height / 2f)
            offset = clampOffset((center - tap) * (DOUBLE_TAP_SCALE - 1f), container)
        }
    }

    fun rotateRight() = rotate(1)

    fun rotateLeft() = rotate(-1)

    fun reset() {
        scale = MIN_SCALE
        offset = Offset.Zero
        // Volta ao giro 0 pelo caminho mais curto.
        quarterTurns -= Math.floorMod(quarterTurns, 4).let { if (it == 3) -1 else it }
    }

    private fun rotate(direction: Int) {
        quarterTurns += direction
        scale = MIN_SCALE
        offset = Offset.Zero
    }

    /** Com escala s, a foto sobra (s − 1)/2 do tamanho para cada lado: é o máximo de arraste. */
    private fun clampOffset(value: Offset, container: Size): Offset {
        val maxX = container.width * (scale - 1f) / 2f
        val maxY = container.height * (scale - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 6f
        const val DOUBLE_TAP_SCALE = 2.5f
        private const val EPSILON = 0.01f
    }
}

/**
 * Visualizador de foto em tela cheia (fundo preto, barra com Fechar, Girar ←/→ e Restaurar).
 * [content] desenha a imagem (o design system não depende do Coil) no modificador recebido, que
 * já traz os gestos e a transformação.
 *
 * Sem [onSaveRotation] só a visualização gira. Com ele, fechar (botão, voltar ou "Salvar giro")
 * com a foto girada chama [onSaveRotation] com o giro em graus (90/180/270, sentido horário),
 * para quem chamou gravar no arquivo.
 */
@Composable
fun ZoomablePhotoViewer(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    state: ZoomablePhotoState = remember { ZoomablePhotoState() },
    onSaveRotation: ((Int) -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val close: () -> Unit = {
        val degrees = state.rotationDegrees
        if (onSaveRotation != null && degrees != 0) onSaveRotation(degrees)
        onClose()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Só o giro pelos botões anima (180 ms); zoom e arraste seguem o dedo.
        val animatedRotation by animateFloatAsState(
            targetValue = state.quarterTurns * 90f,
            animationSpec = tween(ROTATION_ANIMATION_MS),
            label = "photoRotation",
        )
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag(ZOOMABLE_PHOTO_VIEWER_TAG),
        ) {
            content(
                Modifier
                    .fillMaxSize()
                    .pointerInput(state) {
                        detectTapGestures(onDoubleTap = { tap -> state.doubleTap(tap, size.toSize()) })
                    }
                    .pointerInput(state) {
                        detectTransformGestures { _, pan, zoom, _ -> state.transform(zoom, pan, size.toSize()) }
                    }
                    // Leituras no bloco do graphicsLayer: o gesto só redesenha, não recompõe.
                    .graphicsLayer {
                        scaleX = state.scale
                        scaleY = state.scale
                        translationX = state.offset.x
                        translationY = state.offset.y
                        rotationZ = animatedRotation
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Spacing.s, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
                IconButton(onClick = close, colors = colors) {
                    Icon(Icons.Filled.Close, contentDescription = "Fechar foto")
                }
                Box(modifier = Modifier.weight(1f))
                IconButton(onClick = state::rotateLeft, colors = colors) {
                    Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Girar para a esquerda")
                }
                IconButton(onClick = state::rotateRight, colors = colors) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Girar para a direita")
                }
                IconButton(onClick = state::reset, colors = colors) {
                    Icon(Icons.Filled.ZoomOutMap, contentDescription = "Restaurar foto")
                }
                if (onSaveRotation != null && state.rotationDegrees != 0) {
                    IconButton(onClick = close, colors = colors) {
                        Icon(Icons.Filled.Check, contentDescription = "Salvar giro")
                    }
                }
            }

            val rotationPending = onSaveRotation != null && state.rotationDegrees != 0
            Text(
                if (rotationPending) {
                    "O giro é salvo na foto ao fechar (Restaurar desfaz)"
                } else {
                    "Pinça ou duplo toque para ampliar"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(Spacing.m),
            )
        }
    }
}

const val ZOOMABLE_PHOTO_VIEWER_TAG = "zoomable_photo_viewer"
private const val ROTATION_ANIMATION_MS = 180
