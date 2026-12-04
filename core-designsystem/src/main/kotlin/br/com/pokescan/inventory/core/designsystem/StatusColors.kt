package br.com.pokescan.inventory.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Cores de status que o Material 3 não tem: sucesso (verde) e atenção (âmbar). */
@Immutable
data class StatusColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

internal val LightStatusColors = StatusColors(
    success = Color(0xFF2E6B3F),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFC8EFCF),
    onSuccessContainer = Color(0xFF0F4F24),
    warning = Color(0xFF7A5900),
    warningContainer = Color(0xFFFFE6B0),
    onWarningContainer = Color(0xFF5C4300),
)

internal val DarkStatusColors = StatusColors(
    success = Color(0xFF99D5A4),
    onSuccess = Color(0xFF00391A),
    successContainer = Color(0xFF1C4D2B),
    onSuccessContainer = Color(0xFFC8EFCF),
    warning = Color(0xFFEBC26C),
    warningContainer = Color(0xFF4F3A00),
    onWarningContainer = Color(0xFFFFE6B0),
)

internal val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }
