package br.com.pokescan.inventory.core.designsystem

import android.content.res.Configuration
import androidx.compose.ui.tooling.preview.Preview

/** Prévia da tela nos temas claro e escuro (Android Studio → Split/Design). */
@Preview(name = "Claro", showBackground = true)
@Preview(name = "Escuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
annotation class ThemePreviews
