package br.com.pokescan.inventory.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext

/**
 * Tema do app. Por padrão usa a paleta própria (índigo suave), para o app ter identidade e as
 * fotos das cartas não brigarem com as cores do papel de parede. `dynamicColor = true` volta às
 * cores do sistema (Material You, Android 12+).
 */
@Composable
fun PokeScanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> PokeScanDarkColors
        else -> PokeScanLightColors
    }

    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = PokeScanTypography,
            shapes = PokeScanShapes,
            content = content,
        )
    }
}

/** Acesso às cores de status (sucesso/atenção) junto do [MaterialTheme]. */
object PokeScanTheme {
    val statusColors: StatusColors
        @Composable get() = LocalStatusColors.current
}
