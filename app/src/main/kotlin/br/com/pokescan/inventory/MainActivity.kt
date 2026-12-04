package br.com.pokescan.inventory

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
        setContent {
            PokeScanTheme {
                PokeScanAppRoot()
            }
        }
    }
}
