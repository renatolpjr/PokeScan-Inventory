package br.com.pokescan.inventory

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import br.com.pokescan.inventory.navigation.PokeScanAppRoot
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge-to-edge em todas as versões (no Android 15+ com targetSdk 35 ele já é obrigatório).
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A barra inferior do app já pinta a área da navegação do sistema: sem o véu translúcido
        // que o Android põe por cima na navegação por 3 botões.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            PokeScanTheme {
                PokeScanAppRoot()
            }
        }
    }
}
