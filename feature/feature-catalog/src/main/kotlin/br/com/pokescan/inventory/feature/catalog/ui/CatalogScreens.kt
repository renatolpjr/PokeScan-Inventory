package br.com.pokescan.inventory.feature.catalog.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import br.com.pokescan.inventory.core.designsystem.EmptyState
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.pokescan.inventory.domain.inventory.CatalogCardInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSetInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSource
import br.com.pokescan.inventory.domain.inventory.CatalogSources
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
        contentPadding = PaddingValues(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        item {
            Text(
                "Catálogo",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = Spacing.xs),
            )
        }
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
            SourcePanel(state = state, onChoose = viewModel::escolherFonte)
        }
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::buscar,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                label = { Text("Buscar coleção, sigla ou id") },
                shape = MaterialTheme.shapes.extraLarge,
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
                EmptyState(
                    title = if (state.totalSets == 0) {
                        "Nenhuma coleção de ${catalogLanguageLabel(state.language)} no aparelho ainda. " +
                            "Toque em \"Sincronizar ${catalogLanguageLabel(state.language)}\"."
                    } else {
                        "Nenhuma coleção encontrada para \"${state.query}\"."
                    },
                    icon = Icons.Outlined.CollectionsBookmark,
                )
            }
        }

        items(state.sets, key = { "${it.language}:${it.id}" }) { set ->
            Column(modifier = Modifier.animateItem()) {
                SetRow(
                    set = set,
                    syncing = state.syncStatus.isSyncing(set),
                    onClick = { onOpenSet(set.language, set.id) },
                    onSync = { viewModel.sincronizarColecao(set.id) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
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
    SectionCard {
        Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            SectionHeader(title = "Sincronização do catálogo", icon = Icons.Outlined.CloudSync)
            Text(statusText(status), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            val fracao by animateFloatAsState(
                if (status.total > 0) (status.done.toFloat() / status.total).coerceIn(0f, 1f) else 0f,
                label = "progresso-sincronizacao",
            )
            when {
                status.state == CatalogSyncState.RUNNING && status.total > 0 -> LinearProgressIndicator(
                    progress = { fracao },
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
    CatalogSyncState.WAITING_QUOTA -> "Pausada pela cota da PokéWallet" +
        (status.resumeAt?.let { " — continua sozinha por volta de ${formatTime(it)}." } ?: " — continua sozinha quando a cota liberar.")
    CatalogSyncState.FAILED -> "A última sincronização falhou. Verifique a internet e tente de novo."
    CatalogSyncState.IDLE -> "Nenhuma sincronização em andamento."
}

/** Escolha da fonte do idioma selecionado: TCGdex (padrão) ou PokéWallet. */
@Composable
private fun SourcePanel(state: CatalogUiState, onChoose: (CatalogSource) -> Unit) {
    val language = catalogLanguageLabel(state.language)
    SectionCard {
        Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text("Fonte dos dados de $language", style = MaterialTheme.typography.titleSmall)
            if (!state.pokeWalletAvailable) {
                Text(
                    "Só a TCGdex tem o catálogo de $language.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CatalogSource.entries.forEach { source ->
                    FilterChip(
                        selected = state.source == source,
                        onClick = { onChoose(source) },
                        label = { Text(source.label) },
                    )
                }
            }
            val pw = state.pokeWallet
            val text = when {
                state.source == CatalogSource.TCGDEX ->
                    "Os botões de sincronizar baixam $language da TCGdex. Coleções já baixadas de outra fonte continuam no aparelho."
                pw != null && !pw.configured ->
                    "Falta a chave da PokéWallet: cole em Ajustes → Fontes de dados antes de sincronizar."
                else -> buildString {
                    append("Os botões de sincronizar baixam $language da PokéWallet")
                    if (state.language.startsWith("zh")) append(" (coleções da China continental, chinês simplificado)")
                    append(". Cada coleção custa 1 consulta; a cota é de ${pw?.hourlyLimit ?: 100}/hora")
                    if (pw != null) append(" (usadas ${pw.usedThisHour} nesta hora, ${pw.usedToday}/${pw.dailyLimit} hoje)")
                    append(". Se a cota acabar, a sincronização pausa e continua sozinha depois. ")
                    append("As imagens também gastam cota e só carregam quando você toca na carta.")
                }
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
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
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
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
            val source = if (CatalogSources.isPokeWallet(set.id)) "PokéWallet · " else ""
            Text("$source$code${set.id}$date\n$synced", style = MaterialTheme.typography.bodySmall)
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
                    if (state.fromPokeWallet) {
                        Text(
                            "Coleção da PokéWallet. Cada imagem gasta 1 consulta da cota: toque numa carta para ver a imagem.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                    FilledTonalButton(onClick = viewModel::sincronizar, enabled = !state.syncingThisSet) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Sincronizar esta coleção")
                    }
                }
            }
        }
        if (!state.loading && state.cards.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    title = "Nenhuma carta desta coleção no aparelho. Toque em \"Sincronizar esta coleção\".",
                    icon = Icons.Outlined.CollectionsBookmark,
                )
            }
        }
        items(state.cards, key = { it.id }) { card -> CardTile(card, loadOnTap = state.fromPokeWallet) }
    }
}

/**
 * Carta da grade. Com [loadOnTap] (PokéWallet) a imagem só é baixada depois de um toque, porque
 * cada download conta na cota; depois disso o cache de disco do Coil guarda a imagem.
 */
@Composable
private fun CardTile(card: CatalogCardInfo, loadOnTap: Boolean) {
    var showImage by rememberSaveable(card.id) { mutableStateOf(!loadOnTap) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(63f / 88f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(if (showImage) Modifier else Modifier.clickable { showImage = true }),
            contentAlignment = Alignment.Center,
        ) {
            if (card.imageBaseUrl != null && !showImage) {
                Text(
                    "toque para\nver a imagem",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else if (card.imageBaseUrl != null) {
                AsyncImage(
                    model = CatalogSources.lowResImage(card.imageBaseUrl),
                    contentDescription = "Carta ${card.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    "sem imagem",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            card.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        Text(
            listOfNotNull("#${card.localId}", card.originalName).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

private fun formatTime(millis: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
