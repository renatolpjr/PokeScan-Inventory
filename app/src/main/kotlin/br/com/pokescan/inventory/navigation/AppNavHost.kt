package br.com.pokescan.inventory.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Reviews
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import br.com.pokescan.inventory.feature.capture.ui.CaptureRoute
import br.com.pokescan.inventory.feature.inventory.ui.CardDetailRoute
import br.com.pokescan.inventory.feature.inventory.ui.InventoryRoute
import br.com.pokescan.inventory.feature.inventory.ui.QuickReviewRoute
import br.com.pokescan.inventory.feature.settings.ui.SettingsRoute

object Routes {
    const val CAPTURA = "captura"
    const val INVENTARIO = "inventario"
    const val REVISAO = "revisao"
    const val CONFIG = "configuracoes"
    const val DETALHE = "detalhe/{itemId}"

    fun detalhe(itemId: String) = "detalhe/$itemId"
}

private data class BottomItem(
    val route: String,
    val label: String,
    val icon: @Composable () -> Unit,
)

@Composable
fun PokeScanAppRoot() {
    val navController = rememberNavController()
    val items = listOf(
        BottomItem(Routes.CAPTURA, "Captura", { Icon(Icons.Outlined.CameraAlt, contentDescription = "Captura") }),
        BottomItem(Routes.INVENTARIO, "Inventário", { Icon(Icons.Outlined.Inventory2, contentDescription = "Inventário") }),
        BottomItem(Routes.REVISAO, "Revisão", { Icon(Icons.Outlined.Reviews, contentDescription = "Revisão rápida") }),
        BottomItem(Routes.CONFIG, "Configurações", { Icon(Icons.Outlined.Settings, contentDescription = "Configurações") }),
    )

    Scaffold(
        bottomBar = { AppBottomBar(navController = navController, items = items) },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.CAPTURA,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.CAPTURA) {
                CaptureRoute()
            }
            composable(Routes.INVENTARIO) {
                InventoryRoute(
                    onOpenDetail = { navController.navigate(Routes.detalhe(it)) },
                    onOpenQuickReview = { navController.navigate(Routes.REVISAO) },
                )
            }
            composable(Routes.REVISAO) {
                QuickReviewRoute(
                    onOpenDetail = { navController.navigate(Routes.detalhe(it)) },
                )
            }
            composable(Routes.CONFIG) {
                SettingsRoute()
            }
            composable(Routes.DETALHE) {
                CardDetailRoute(
                    onBack = { navController.popBackStack() },
                    onDeleted = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun AppBottomBar(
    navController: NavHostController,
    items: List<BottomItem>,
) {
    val navBackStackEntry = navController.currentBackStackEntryAsState().value
    val destination = navBackStackEntry?.destination

    NavigationBar {
        items.forEach { item ->
            val selected = destination?.hierarchy?.any { it.route == item.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = item.icon,
                label = { Text(item.label) },
            )
        }
    }
}
