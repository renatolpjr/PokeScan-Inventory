package br.com.pokescan.inventory

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import br.com.pokescan.inventory.navigation.PokeScanAppRoot
import br.com.pokescan.inventory.ui.theme.PokeScanTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PokeScanTheme {
                PokeScanAppRoot()
            }
        }
    }
}
