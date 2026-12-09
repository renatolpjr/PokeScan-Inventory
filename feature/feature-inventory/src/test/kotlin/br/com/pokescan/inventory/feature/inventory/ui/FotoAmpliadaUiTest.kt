package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import br.com.pokescan.inventory.core.designsystem.ZOOMABLE_PHOTO_VIEWER_TAG
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tocar na foto abre o visualizador; girar e fechar funcionam. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class FotoAmpliadaUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `tocar na foto abre o visualizador com girar e fechar`() {
        compose.setContent {
            FotoComAmpliar(
                model = "file:///cartas/foto.jpg",
                descricao = "Foto da carta Slakoth",
                modifier = Modifier.size(200.dp),
            )
        }
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertDoesNotExist()

        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertIsDisplayed()

        compose.onNodeWithContentDescription("Girar para a direita").performClick()
        compose.onNodeWithContentDescription("Girar para a esquerda").performClick()
        compose.onNodeWithContentDescription("Restaurar foto").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertIsDisplayed()

        compose.onNodeWithContentDescription("Fechar foto").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertDoesNotExist()
    }

    @Test
    fun `fechar com a foto girada grava o giro e sem giro nao grava`() {
        val gravados = mutableListOf<Int>()
        compose.setContent {
            FotoComAmpliar(
                model = "file:///cartas/foto.jpg",
                descricao = "Foto da carta Slakoth",
                modifier = Modifier.size(200.dp),
                onSalvarGiro = { gravados += it },
            )
        }
        // Girou e desfez: nada a gravar.
        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithContentDescription("Girar para a direita").performClick()
        compose.onNodeWithContentDescription("Girar para a esquerda").performClick()
        compose.onNodeWithContentDescription("Salvar giro").assertDoesNotExist()
        compose.onNodeWithContentDescription("Fechar foto").performClick()
        assertThat(gravados).isEmpty()

        // Girou à esquerda e fechou: grava 270° (sentido horário).
        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithContentDescription("Girar para a esquerda").performClick()
        compose.onNodeWithContentDescription("Fechar foto").performClick()
        assertThat(gravados).containsExactly(270)

        // Botão "Salvar giro" grava e fecha.
        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithContentDescription("Girar para a direita").performClick()
        compose.onNodeWithContentDescription("Salvar giro").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertDoesNotExist()
        assertThat(gravados).containsExactly(270, 90).inOrder()
    }

    @Test
    fun `sem onSalvarGiro o giro e so visual e nao ha botao salvar`() {
        compose.setContent {
            FotoComAmpliar(
                model = "https://assets.tcgdex.net/carta.png",
                descricao = "Foto da carta Slakoth",
                modifier = Modifier.size(200.dp),
            )
        }
        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithContentDescription("Girar para a direita").performClick()
        compose.onNodeWithContentDescription("Salvar giro").assertDoesNotExist()
        compose.onNodeWithContentDescription("Fechar foto").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertDoesNotExist()
    }

    @Test
    fun `foto local e imagem da internet`() {
        assertThat("content://com.android.externalstorage.documents/tree/x/document/y.jpg".ehFotoLocal()).isTrue()
        assertThat("file:///data/user/0/app/files/fotos/a.jpg".ehFotoLocal()).isTrue()
        assertThat("https://assets.tcgdex.net/pt/sv/sv1/1/high.png".ehFotoLocal()).isFalse()
        assertThat(null.ehFotoLocal()).isFalse()
    }

    @Test
    fun `foto desabilitada (carta do lado na revisao) nao abre`() {
        compose.setContent {
            FotoComAmpliar(
                model = "file:///cartas/foto.jpg",
                descricao = "Foto da carta Slakoth",
                modifier = Modifier.size(200.dp),
                habilitado = false,
            )
        }
        compose.onNodeWithContentDescription("Foto da carta Slakoth").performClick()
        compose.onNodeWithTag(ZOOMABLE_PHOTO_VIEWER_TAG).assertDoesNotExist()
    }
}
