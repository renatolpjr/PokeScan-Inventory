package br.com.pokescan.inventory.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Reviews
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Reviews
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import br.com.pokescan.inventory.feature.capture.ui.CaptureRoute
import br.com.pokescan.inventory.feature.catalog.ui.CatalogRoute
import br.com.pokescan.inventory.feature.catalog.ui.CatalogSetRoute
import br.com.pokescan.inventory.feature.inventory.ui.CardDetailRoute
import br.com.pokescan.inventory.feature.inventory.ui.InventoryRoute
import br.com.pokescan.inventory.feature.inventory.ui.QuickReviewRoute
import br.com.pokescan.inventory.feature.settings.ui.LogsRoute
import br.com.pokescan.inventory.feature.settings.ui.SettingsRoute
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

/** Rotas type-safe (Navigation Compose 2.8+). */
@Serializable
data object CapturaRoute

@Serializable
data object InventarioRoute

@Serializable
data object RevisaoRoute

@Serializable
data object ConfiguracoesRoute

@Serializable
data object CatalogoRoute

@Serializable
data object RegistrosRoute

/** `language` e `setId` são lidos pelo `CatalogSetViewModel` via `SavedStateHandle`. */
@Serializable
data class ColecaoRoute(val language: String, val setId: String)

/** O nome `itemId` é lido pelo `CardDetailViewModel` via `SavedStateHandle`. */
@Serializable
data class DetalheRoute(val itemId: String, val aviso: String? = null)

private data class BottomItem(
    val route: Any,
    val routeClass: KClass<*>,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val contentDescription: String,
)

private val bottomItems = listOf(
    BottomItem(CapturaRoute, CapturaRoute::class, "Captura", Icons.Outlined.CameraAlt, Icons.Filled.CameraAlt, "Captura"),
    BottomItem(InventarioRoute, InventarioRoute::class, "Inventário", Icons.Outlined.Inventory2, Icons.Filled.Inventory2, "Inventário"),
    BottomItem(RevisaoRoute, RevisaoRoute::class, "Revisão", Icons.Outlined.Reviews, Icons.Filled.Reviews, "Revisão rápida"),
    BottomItem(CatalogoRoute, CatalogoRoute::class, "Catálogo", Icons.Outlined.CollectionsBookmark, Icons.Filled.CollectionsBookmark, "Catálogo de cartas"),
    BottomItem(ConfiguracoesRoute, ConfiguracoesRoute::class, "Ajustes", Icons.Outlined.Settings, Icons.Filled.Settings, "Configurações"),
)

@Composable
fun PokeScanAppRoot() {
    val navController = rememberNavController()

    Scaffold(
        bottomBar = { AppBottomBar(navController = navController) },
        // Só a barra inferior entra no padding: a barra de status fica com cada tela (a Captura
        // desenha a câmera por baixo dela; as outras aplicam o inset em [StatusBarSafe]).
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = CapturaRoute,
            // consumeWindowInsets: os Scaffold internos (Detalhe, Revisão, Configurações)
            // não aplicam de novo os insets das barras do sistema.
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
            // Transição curta e discreta entre telas (só opacidade: barato e sem "saltos").
            enterTransition = { fadeIn(tween(TRANSITION_MS)) },
            exitTransition = { fadeOut(tween(TRANSITION_MS)) },
            popEnterTransition = { fadeIn(tween(TRANSITION_MS)) },
            popExitTransition = { fadeOut(tween(TRANSITION_MS)) },
        ) {
            composable<CapturaRoute> {
                CaptureRoute()
            }
            composable<InventarioRoute> {
                StatusBarSafe {
                    InventoryRoute(
                        onOpenDetail = { navController.navigate(DetalheRoute(itemId = it)) },
                        // Revisão é uma aba: abrir como troca de aba (não empilhar sobre o Inventário),
                        // senão voltar ao Inventário restaurava a pilha "Inventário → Revisão".
                        onOpenQuickReview = { navController.navigateToTab(RevisaoRoute) },
                        onOpenCatalog = { navController.navigateToTab(CatalogoRoute) },
                    )
                }
            }
            composable<RevisaoRoute> {
                StatusBarSafe {
                    QuickReviewRoute(
                        onOpenDetail = { navController.navigate(DetalheRoute(itemId = it)) },
                        onOpenCatalog = { navController.navigateToTab(CatalogoRoute) },
                    )
                }
            }
            composable<CatalogoRoute> {
                StatusBarSafe {
                    CatalogRoute(
                        onOpenSet = { language, setId -> navController.navigate(ColecaoRoute(language, setId)) },
                    )
                }
            }
            composable<ColecaoRoute> {
                StatusBarSafe {
                    CatalogSetRoute(onBack = { navController.popBackStack() })
                }
            }
            composable<ConfiguracoesRoute> {
                StatusBarSafe {
                    SettingsRoute(onOpenLogs = { navController.navigate(RegistrosRoute) })
                }
            }
            composable<RegistrosRoute> {
                StatusBarSafe {
                    LogsRoute(onBack = { navController.popBackStack() })
                }
            }
            composable<DetalheRoute> {
                StatusBarSafe {
                    CardDetailRoute(
                        onBack = { navController.popBackStack() },
                        onDeleted = { navController.popBackStack() },
                        onOpenCatalog = { navController.navigateToTab(CatalogoRoute) },
                        onReprocessed = { novoId, mensagem ->
                            // Troca o detalhe pelo item novo: voltar leva para onde estava antes.
                            navController.navigate(DetalheRoute(itemId = novoId, aviso = mensagem)) {
                                popUpTo<DetalheRoute> { inclusive = true }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppBottomBar(navController: NavHostController) {
    val destination = navController.currentBackStackEntryAsState().value?.destination

    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        bottomItems.forEach { item ->
            val selected = destination?.hierarchy?.any { it.hasRoute(item.routeClass) } == true
            NavigationBarItem(
                selected = selected,
                onClick = { navController.navigateToTab(item.route) },
                // Ícone preenchido na aba ativa, contornado nas demais (padrão do Material 3).
                icon = {
                    Icon(
                        if (selected) item.selectedIcon else item.icon,
                        contentDescription = item.contentDescription,
                    )
                },
                label = { Text(item.label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            )
        }
    }
}

private const val TRANSITION_MS = 180

/** Aplica (e consome) o inset da barra de status: o conteúdo começa logo abaixo dela. */
@Composable
private fun StatusBarSafe(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) { content() }
}

/** Troca de aba da barra inferior: cada aba mantém (e restaura) o próprio histórico. */
private fun NavHostController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
