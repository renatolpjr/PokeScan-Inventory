package br.com.pokescan.inventory.core.designsystem

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ZoomablePhotoStateTest {

    private val tela = Size(1000f, 2000f)

    @Test
    fun `girar acumula 0 90 180 270 e volta a 0 nos dois sentidos`() {
        val state = ZoomablePhotoState()
        val direita = (1..5).map { state.rotateRight(); state.rotationDegrees }
        assertThat(direita).containsExactly(90, 180, 270, 0, 90).inOrder()

        val outro = ZoomablePhotoState()
        outro.rotateLeft()
        assertThat(outro.rotationDegrees).isEqualTo(270)
    }

    @Test
    fun `girar volta o zoom e o arraste`() {
        val state = ZoomablePhotoState()
        state.transform(zoom = 3f, pan = Offset(100f, 100f), container = tela)
        state.rotateRight()
        assertThat(state.scale).isEqualTo(1f)
        assertThat(state.offset).isEqualTo(Offset.Zero)
    }

    @Test
    fun `zoom fica entre 1x e 6x`() {
        val state = ZoomablePhotoState()
        state.transform(zoom = 0.2f, pan = Offset.Zero, container = tela)
        assertThat(state.scale).isEqualTo(ZoomablePhotoState.MIN_SCALE)
        state.transform(zoom = 50f, pan = Offset.Zero, container = tela)
        assertThat(state.scale).isEqualTo(ZoomablePhotoState.MAX_SCALE)
    }

    @Test
    fun `arraste so com zoom e limitado as bordas`() {
        val state = ZoomablePhotoState()
        state.transform(zoom = 1f, pan = Offset(300f, 300f), container = tela)
        assertThat(state.offset).isEqualTo(Offset.Zero)

        // 2x: sobra metade da tela para cada lado (500 × 1000).
        state.transform(zoom = 2f, pan = Offset(5000f, -5000f), container = tela)
        assertThat(state.offset).isEqualTo(Offset(500f, -1000f))
    }

    @Test
    fun `duplo toque alterna 1x e 2,5x no ponto tocado`() {
        val state = ZoomablePhotoState()
        state.doubleTap(Offset(500f, 1000f), tela)
        assertThat(state.scale).isEqualTo(ZoomablePhotoState.DOUBLE_TAP_SCALE)
        assertThat(state.offset).isEqualTo(Offset.Zero) // tocou no centro

        state.doubleTap(Offset(500f, 1000f), tela)
        assertThat(state.scale).isEqualTo(1f)

        state.doubleTap(Offset(0f, 0f), tela) // canto: aproxima no canto, dentro das bordas
        assertThat(state.offset.x).isGreaterThan(0f)
        assertThat(state.offset.x).isAtMost(1000f * (ZoomablePhotoState.DOUBLE_TAP_SCALE - 1f) / 2f)
    }

    @Test
    fun `restaurar volta zoom e giro`() {
        val state = ZoomablePhotoState()
        repeat(3) { state.rotateRight() }
        state.transform(zoom = 4f, pan = Offset(10f, 10f), container = tela)
        state.reset()
        assertThat(state.scale).isEqualTo(1f)
        assertThat(state.offset).isEqualTo(Offset.Zero)
        assertThat(state.rotationDegrees).isEqualTo(0)
    }
}
