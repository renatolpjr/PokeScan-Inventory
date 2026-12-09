package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Campo Nome do detalhe: "Nome (000/000)", com a numeração acompanhando o campo Número. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class CampoNomeUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `campo nome mostra a numeracao e acompanha o numero preenchido`() {
        var numero by mutableStateOf("079/071")
        compose.setContent {
            PokeScanTheme {
                CampoTexto(
                    label = "Nome da carta",
                    value = "Excadrill",
                    sufixo = sufixoNumeracao("Excadrill", numero),
                    testTag = CAMPO_NOME_TAG,
                ) {}
            }
        }
        compose.onNodeWithTag(CAMPO_NOME_TAG).assertIsDisplayed()
        compose.onNodeWithText("Excadrill").assertIsDisplayed()
        compose.onNodeWithText("(079/071)", useUnmergedTree = true).assertIsDisplayed()

        numero = "078/071"
        compose.onNodeWithText("(078/071)", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("(079/071)", useUnmergedTree = true).assertDoesNotExist()
    }
}
