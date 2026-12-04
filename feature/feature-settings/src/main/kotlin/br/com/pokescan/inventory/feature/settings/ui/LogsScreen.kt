package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.material3.CardDefaults
import androidx.compose.ui.draw.clip
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.domain.inventory.logging.AppLogEntry
import br.com.pokescan.inventory.domain.inventory.logging.AppLogFilter
import br.com.pokescan.inventory.domain.inventory.logging.AppLogRepository
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LogPeriod(val label: String) {
    HOJE("Hoje"),
    SETE_DIAS("7 dias"),
    TRINTA_DIAS("30 dias"),
    TUDO("Tudo"),
    PERSONALIZADO("Período…"),
}

data class LogFilterUi(
    val pesquisa: String = "",
    val tipo: LogType? = null,
    val nivel: LogLevel? = null,
    val periodo: LogPeriod = LogPeriod.SETE_DIAS,
    /** Datas locais do período personalizado (inclusivas). */
    val inicio: LocalDate? = null,
    val fim: LocalDate? = null,
) {
    fun toFilter(hoje: LocalDate, zone: ZoneId): AppLogFilter {
        fun inicioDe(dia: LocalDate) = dia.atStartOfDay(zone).toInstant().toEpochMilli()
        val (from, to) = when (periodo) {
            LogPeriod.HOJE -> inicioDe(hoje) to Long.MAX_VALUE
            LogPeriod.SETE_DIAS -> inicioDe(hoje.minusDays(6)) to Long.MAX_VALUE
            LogPeriod.TRINTA_DIAS -> inicioDe(hoje.minusDays(29)) to Long.MAX_VALUE
            LogPeriod.TUDO -> 0L to Long.MAX_VALUE
            LogPeriod.PERSONALIZADO -> {
                val a = inicio ?: hoje
                val b = fim ?: a
                inicioDe(a) to inicioDe(b.plusDays(1)) - 1
            }
        }
        return AppLogFilter(query = pesquisa.trim(), type = tipo, level = nivel, from = from, to = to)
    }

    val descricaoPeriodo: String
        get() = if (periodo == LogPeriod.PERSONALIZADO && inicio != null) {
            val f = DateTimeFormatter.ofPattern("dd/MM")
            if (fim == null || fim == inicio) inicio.format(f) else "${inicio.format(f)} a ${fim.format(f)}"
        } else {
            periodo.label
        }
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class LogsViewModel @Inject constructor(
    private val repository: AppLogRepository,
) : ViewModel() {

    private val _filtro = MutableStateFlow(LogFilterUi())
    val filtro = _filtro.asStateFlow()

    val registros = _filtro
        .debounce(250)
        .flatMapLatest { repository.observe(it.toFilter(LocalDate.now(), ZoneId.systemDefault())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val contagemPorTipo = repository.observeCountByType()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun pesquisar(texto: String) = _filtro.update { it.copy(pesquisa = texto) }
    fun filtrarTipo(tipo: LogType?) = _filtro.update { it.copy(tipo = tipo) }
    fun filtrarNivel(nivel: LogLevel?) = _filtro.update { it.copy(nivel = nivel) }
    fun escolherPeriodo(periodo: LogPeriod) = _filtro.update { it.copy(periodo = periodo) }
    fun escolherIntervalo(inicio: LocalDate, fim: LocalDate?) =
        _filtro.update { it.copy(periodo = LogPeriod.PERSONALIZADO, inicio = inicio, fim = fim) }
    fun limparFiltros() = _filtro.update { LogFilterUi() }

    fun apagarTudo() {
        viewModelScope.launch { repository.clear() }
    }
}

private val HORA = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DIA = DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.forLanguageTag("pt-BR"))
private val DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsRoute(
    onBack: () -> Unit,
    viewModel: LogsViewModel = hiltViewModel(),
) {
    val filtro by viewModel.filtro.collectAsStateWithLifecycle()
    val registros by viewModel.registros.collectAsStateWithLifecycle()
    val contagem by viewModel.contagemPorTipo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmarApagar by remember { mutableStateOf(false) }
    var escolherDatas by remember { mutableStateOf(false) }
    var aberto by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Registros") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            // Limite do Binder: textos muito grandes derrubam o compartilhamento.
                            val texto = registros.joinToString("\n\n") { it.comoTexto() }.take(90_000)
                            val envio = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "Registros do PokéScan")
                                .putExtra(Intent.EXTRA_TEXT, texto.ifEmpty { "Nenhum registro no filtro atual." })
                            context.startActivity(Intent.createChooser(envio, "Compartilhar registros"))
                        },
                        enabled = registros.isNotEmpty(),
                    ) { Icon(Icons.Filled.Share, contentDescription = "Compartilhar registros filtrados") }
                    IconButton(onClick = { confirmarApagar = true }) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Apagar todos os registros")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filtros") {
                Filtros(
                    filtro = filtro,
                    contagem = contagem,
                    total = registros.size,
                    onPesquisar = viewModel::pesquisar,
                    onTipo = viewModel::filtrarTipo,
                    onNivel = viewModel::filtrarNivel,
                    onPeriodo = { periodo ->
                        if (periodo == LogPeriod.PERSONALIZADO) escolherDatas = true else viewModel.escolherPeriodo(periodo)
                    },
                    onLimpar = viewModel::limparFiltros,
                )
            }
            if (registros.isEmpty()) {
                item(key = "vazio") {
                    Text(
                        "Nenhum registro com esses filtros. Os registros aparecem quando o app atualiza preços, " +
                            "busca dados das cartas, reconhece fotos, sincroniza o catálogo ou exporta o CSV.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            var diaAnterior: LocalDate? = null
            registros.forEach { entrada ->
                val dia = Instant.ofEpochMilli(entrada.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
                if (dia != diaAnterior) {
                    diaAnterior = dia
                    item(key = "dia-$dia") {
                        Text(
                            dia.format(DIA).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                item(key = entrada.id) { LinhaRegistro(entrada, onAbrir = { aberto = entrada.id }) }
            }
        }
    }

    if (confirmarApagar) {
        AlertDialog(
            onDismissRequest = { confirmarApagar = false },
            title = { Text("Apagar registros?") },
            text = { Text("Todos os registros serão apagados. Isso não afeta o inventário nem os preços.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.apagarTudo()
                    confirmarApagar = false
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmarApagar = false }) { Text("Cancelar") } },
        )
    }

    aberto?.let { id -> registros.firstOrNull { it.id == id } }?.let { entrada ->
        DetalheRegistroSheet(
            entrada = entrada,
            onFechar = { aberto = null },
            onBuscar = { termo ->
                aberto = null
                viewModel.pesquisar(termo)
            },
        )
    }

    if (escolherDatas) {
        val estado = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { escolherDatas = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        // O seletor devolve meia-noite UTC do dia escolhido.
                        val inicio = estado.selectedStartDateMillis?.let(::diaUtc)
                        if (inicio != null) {
                            viewModel.escolherIntervalo(inicio, estado.selectedEndDateMillis?.let(::diaUtc))
                        }
                        escolherDatas = false
                    },
                    enabled = estado.selectedStartDateMillis != null,
                ) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { escolherDatas = false }) { Text("Cancelar") } },
        ) {
            DateRangePicker(state = estado, modifier = Modifier.weight(1f))
        }
    }
}

private fun diaUtc(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun Filtros(
    filtro: LogFilterUi,
    contagem: Map<LogType, Int>,
    total: Int,
    onPesquisar: (String) -> Unit,
    onTipo: (LogType?) -> Unit,
    onNivel: (LogLevel?) -> Unit,
    onPeriodo: (LogPeriod) -> Unit,
    onLimpar: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = filtro.pesquisa,
            onValueChange = onPesquisar,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Pesquisar nome, coleção, mensagem ou id") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (filtro.pesquisa.isNotEmpty()) {
                    IconButton(onClick = { onPesquisar("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Limpar pesquisa")
                    }
                }
            },
        )
        Text("Tipo", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = filtro.tipo == null, onClick = { onTipo(null) }, label = { Text("Todos") })
            LogType.entries.forEach { tipo ->
                val n = contagem[tipo] ?: 0
                FilterChip(
                    selected = filtro.tipo == tipo,
                    onClick = { onTipo(if (filtro.tipo == tipo) null else tipo) },
                    label = { Text(if (n > 0) "${tipo.label} ($n)" else tipo.label) },
                )
            }
        }
        Text("Nível", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = filtro.nivel == null, onClick = { onNivel(null) }, label = { Text("Todos") })
            LogLevel.entries.forEach { nivel ->
                FilterChip(
                    selected = filtro.nivel == nivel,
                    onClick = { onNivel(if (filtro.nivel == nivel) null else nivel) },
                    label = { Text(nivel.label) },
                    leadingIcon = { IconeNivel(nivel, Modifier.size(18.dp)) },
                )
            }
        }
        Text("Período", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LogPeriod.entries.forEach { periodo ->
                FilterChip(
                    selected = filtro.periodo == periodo,
                    onClick = { onPeriodo(periodo) },
                    label = {
                        Text(if (periodo == LogPeriod.PERSONALIZADO && filtro.periodo == periodo) filtro.descricaoPeriodo else periodo.label)
                    },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (total >= AppLogFilter().limit) "Mostrando os $total mais recentes" else "$total registro(s)",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (filtro != LogFilterUi()) {
                TextButton(onClick = onLimpar) { Text("Limpar filtros") }
            }
        }
    }
}

@Composable
private fun LinhaRegistro(entrada: AppLogEntry, onAbrir: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onAbrir),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconeNivel(entrada.level, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    entrada.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Instant.ofEpochMilli(entrada.timestamp).atZone(ZoneId.systemDefault()).format(HORA),
                    style = MaterialTheme.typography.labelSmall.tabular,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "${entrada.type.label} · ${entrada.message}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Parte do detalhe de um registro: seções "## Requisição", "## Resposta", "## Tempo"... */
internal data class SecaoDetalhe(val titulo: String?, val texto: String)

/**
 * Divide o detalhe nas seções marcadas por linhas `## Título`. O que vem antes da primeira seção
 * (ou um detalhe sem seções) fica numa seção sem título.
 */
internal fun secoesDoDetalhe(detail: String?): List<SecaoDetalhe> {
    if (detail.isNullOrBlank()) return emptyList()
    val secoes = mutableListOf<SecaoDetalhe>()
    var titulo: String? = null
    val atual = StringBuilder()
    fun fechar() {
        val texto = atual.toString().trim('\n', '\r', ' ')
        if (texto.isNotEmpty() || titulo != null) secoes += SecaoDetalhe(titulo, texto)
        atual.clear()
    }
    detail.lines().forEach { linha ->
        if (linha.startsWith("## ")) {
            fechar()
            titulo = linha.removePrefix("## ").trim()
        } else {
            atual.append(linha).append('\n')
        }
    }
    fechar()
    return secoes
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetalheRegistroSheet(entrada: AppLogEntry, onFechar: () -> Unit, onBuscar: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun copiar(texto: String) {
        clipboard.setText(AnnotatedString(texto))
        Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
    }
    ModalBottomSheet(onDismissRequest = onFechar, sheetState = estado) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "cabecalho") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconeNivel(entrada.level, Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(entrada.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { copiar(entrada.comoTexto()) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar registro inteiro")
                        }
                    }
                    Text(
                        "${entrada.type.label} · ${entrada.level.label} · " +
                            Instant.ofEpochMilli(entrada.timestamp).atZone(ZoneId.systemDefault()).format(DATA_HORA),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SelectionContainer { Text(entrada.message, style = MaterialTheme.typography.bodyMedium) }
                    entrada.tcgdexId?.let { id ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SelectionContainer {
                                Text("Carta: $id", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
                            }
                            TextButton(onClick = { onBuscar(id) }) { Text("Ver todos desta carta") }
                        }
                    }
                }
            }
            val secoes = secoesDoDetalhe(entrada.detail)
            if (secoes.isEmpty()) {
                item(key = "sem-detalhe") {
                    Text("Sem detalhes adicionais.", style = MaterialTheme.typography.bodySmall)
                }
            }
            secoes.forEachIndexed { i, secao ->
                item(key = "secao-$i") {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    secao.titulo ?: "Detalhes",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { copiar(secao.texto) }) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = "Copiar ${secao.titulo ?: "detalhes"}",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            SelectionContainer {
                                Text(
                                    secao.texto.ifEmpty { "(vazio)" },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconeNivel(nivel: LogLevel, modifier: Modifier = Modifier) {
    when (nivel) {
        LogLevel.INFO -> Icon(Icons.Filled.Info, contentDescription = "Info", tint = MaterialTheme.colorScheme.primary, modifier = modifier)
        LogLevel.AVISO -> Icon(Icons.Filled.Warning, contentDescription = "Aviso", tint = Color(0xFFE0A100), modifier = modifier)
        LogLevel.ERRO -> Icon(Icons.Filled.Error, contentDescription = "Erro", tint = MaterialTheme.colorScheme.error, modifier = modifier)
    }
}

private fun AppLogEntry.comoTexto(): String = buildString {
    append(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(DATA_HORA))
    append(" [${level.label}] ${type.label} · $title\n$message")
    detail?.let { append("\n").append(it) }
    tcgdexId?.let { append("\nCarta: ").append(it) }
}
