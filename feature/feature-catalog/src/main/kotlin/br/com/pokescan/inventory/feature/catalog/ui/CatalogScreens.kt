package br.com.pokescan.inventory.feature.catalog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.pokescan.inventory.domain.inventory.CatalogCardInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSetInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSyncState
import br.com.pokescan.inventory.domain.inventory.CatalogSyncStatus
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- lista de coleções

@Composable
fun CatalogRoute(
    onOpenSet: (language: String, setId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CatalogViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SyncPanel(
                state = state,
                onSyncAll = viewModel::sincronizarTudo,
                onSyncLanguage = viewModel::sincronizarIdioma,
                onToggleAuto = viewModel::alternarSincronizacaoAutomatica,
            )
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.languages.forEach { code ->
                    FilterChip(
                        selected = code == state.language,
                        onClick = { viewModel.selecionarIdioma(code) },
                        label = { Text(catalogLanguageLabel(code)) },
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::buscar,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                label = { Text("Buscar coleção, sigla ou id") },
            )
        }
        item {
            Text(
                text = "${state.totalSets} coleções · ${state.syncedSets} com cartas baixadas · ${state.totalCards} cartas",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!state.loading && state.sets.isEmpty()) {
            item {
                Text(
                    text = if (state.totalSets == 0) {
                        "Nenhuma coleção de ${catalogLanguageLabel(state.language)} no aparelho ainda. " +
                            "Toque em \"Sincronizar ${catalogLanguageLabel(state.language)}\"."
                    } else {
                        "Nenhuma coleção encontrada para \"${state.query}\"."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }

        items(state.sets, key = { "${it.language}:${it.id}" }) { set ->
            SetRow(
                set = set,
                syncing = state.syncStatus.isSyncing(set),
                onClick = { onOpenSet(set.language, set.id) },
                onSync = { viewModel.sincronizarColecao(set.id) },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun SyncPanel(
    state: CatalogUiState,
    onSyncAll: () -> Unit,
    onSyncLanguage: () -> Unit,
    onToggleAuto: (Boolean) -> Unit,
) {
    val status = state.syncStatus
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sincronização com a TCGdex", style = MaterialTheme.typography.titleMedium)
            Text(statusText(status), style = MaterialTheme.typography.bodyMedium)

            when {
                status.state == CatalogSyncState.RUNNING && status.total > 0 -> LinearProgressIndicator(
                    progress = { (status.done.toFloat() / status.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                status.isActive -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onSyncAll, enabled = !status.isActive, modifier = Modifier.weight(1f)) {
                    Text("Sincronizar tudo")
                }
                OutlinedButton(onClick = onSyncLanguage, enabled = !status.isActive, modifier = Modifier.weight(1f)) {
                    Text("Só ${catalogLanguageLabel(state.language)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = state.autoSyncEnabled, role = Role.Switch, onValueChange = onToggleAuto),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sincronização automática", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Atualiza os 4 catálogos uma vez por semana, só com internet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.autoSyncEnabled, onCheckedChange = null)
            }
        }
    }
}

private fun statusText(status: CatalogSyncStatus): String = when (status.state) {
    CatalogSyncState.RUNNING -> {
        val scope = status.setId?.let { "coleção $it" }
            ?: status.language?.let(::catalogLanguageLabel)
            ?: "catálogo"
        val progress = if (status.total > 0) " — ${status.done} de ${status.total}" else ""
        val current = status.currentSetName?.let { " · $it" }.orEmpty()
        "Sincronizando $scope$progress$current"
    }
    CatalogSyncState.QUEUED -> "Na fila — começa quando houver internet."
    CatalogSyncState.WAITING_RETRY -> "A última tentativa falhou (rede). Uma nova tentativa já está agendada."
    CatalogSyncState.FAILED -> "A última sincronização falhou. Verifique a internet e tente de novo."
    CatalogSyncState.IDLE -> "Nenhuma sincronização em andamento."
}

private fun CatalogSyncStatus.isSyncing(set: CatalogSetInfo): Boolean = state == CatalogSyncState.RUNNING && (
    setId == set.id || (setId == null && language == set.language && currentSetName == set.name)
    )

@Composable
private fun SetRow(
    set: CatalogSetInfo,
    syncing: Boolean,
    onClick: () -> Unit,
    onSync: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            AsyncImage(
                model = set.symbolUrl?.let { "$it.png" },
                contentDescription = null,
                modifier = Modifier.size(32.dp),
            )
        },
        headlineContent = { Text(set.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val code = set.printedCode?.let { "$it · " }.orEmpty()
            val date = set.releaseDate?.let { " · $it" }.orEmpty()
            val synced = set.lastSyncedAt?.let { "atualizada ${formatDate(it)}" } ?: "cartas não baixadas"
            Text("$code${set.id}$date\n$synced", style = MaterialTheme.typography.bodySmall)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val expected = set.expectedCards?.toString() ?: "?"
                if (set.isComplete) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Completa",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(" ${set.syncedCards}/$expected", style = MaterialTheme.typography.labelLarge)
                if (syncing) {
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = onSync) {
                        Icon(Icons.Filled.Sync, contentDescription = "Sincronizar ${set.name}")
                    }
                }
            }
        },
    )
}

// ---------------------------------------------------------------- cartas de uma coleção

@Composable
fun CatalogSetRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CatalogSetViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val set = state.set

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                }
                Text(
                    text = set?.name ?: "Coleção",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (set != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = set.logoUrl?.let { "$it.png" },
                        contentDescription = "Logo de ${set.name}",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f),
                        contentScale = ContentScale.Fit,
                    )
                    val code = set.printedCode?.let { "Sigla $it · " }.orEmpty()
                    Text(
                        "$code${catalogLanguageLabel(set.language)} · id ${set.id}" +
                            (set.releaseDate?.let { " · lançada em $it" }.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "${set.syncedCards} de ${set.expectedCards ?: "?"} cartas no aparelho" +
                            (set.printedTotal?.let { " (numeração impressa até $it)" }.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        set.lastSyncedAt?.let { "Última atualização: ${formatDate(it)}" } ?: "Cartas ainda não baixadas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.syncingThisSet) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Button(onClick = viewModel::sincronizar, enabled = !state.syncingThisSet) {
                        Icon(Icons.Filled.Sync, contentDescription = null)
                        Text("  Sincronizar esta coleção")
                    }
                }
            }
        }
        if (!state.loading && state.cards.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Nenhuma carta desta coleção no aparelho. Toque em \"Sincronizar esta coleção\".",
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(state.cards, key = { it.id }) { card -> CardTile(card) }
    }
}

@Composable
private fun CardTile(card: CatalogCardInfo) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(63f / 88f)
                .clip(RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (card.imageBaseUrl != null) {
                AsyncImage(
                    model = "${card.imageBaseUrl}/low.webp",
                    contentDescription = "Carta ${card.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text("sem imagem", style = MaterialTheme.typography.labelSmall)
            }
        }
        Text(card.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "#${card.localId}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))
