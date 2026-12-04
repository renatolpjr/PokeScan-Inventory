package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.Icons
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.domain.inventory.carddata.BackupStatus
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataBackupSettings
import br.com.pokescan.inventory.core.designsystem.ObserveAsEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class CardDataSettingsViewModel @Inject constructor(
    private val backupSettings: CardDataBackupSettings,
) : ViewModel() {

    val status = backupSettings.observeStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _eventos = Channel<String>(Channel.BUFFERED)
    val eventos = _eventos.receiveAsFlow()

    fun salvarChave(chave: String) {
        viewModelScope.launch {
            runCatching { backupSettings.saveKey(chave.trim()) }
                .onSuccess { _eventos.send("Chave da PokéWallet salva com criptografia.") }
                .onFailure { _eventos.send("Não foi possível salvar a chave.") }
        }
    }

    fun removerChave() {
        viewModelScope.launch {
            runCatching { backupSettings.clearKey() }
            _eventos.send("Chave da PokéWallet removida dos Ajustes.")
        }
    }
}

/** Ajustes → Fontes de dados das cartas: cache local, TCGdex e PokéWallet (backup). */
@Composable
fun CardDataSourcesSection(
    onMensagem: suspend (String) -> Unit,
    viewModel: CardDataSettingsViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.eventos) { onMensagem(it) }
    CardDataSourcesContent(status, onSalvar = viewModel::salvarChave, onRemover = viewModel::removerChave)
}

@Composable
private fun CardDataSourcesContent(
    status: BackupStatus?,
    onSalvar: (String) -> Unit,
    onRemover: () -> Unit,
) {
    // remember (não rememberSaveable): a chave não deve ir para o estado salvo da Activity.
    var chave by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current
    Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(title = "Dados das cartas", icon = Icons.Outlined.Storage)
        Text(
            "Ordem de consulta: catálogo no aparelho (válido por 30 dias) → TCGdex (até 4 s) → " +
                "PokéWallet, só quando a TCGdex falha ou não tem a carta (ou a raridade).",
            style = MaterialTheme.typography.bodyMedium,
        )

        Text("PokéWallet (backup)", style = MaterialTheme.typography.titleSmall)
        Text(
            when {
                status == null -> "Carregando…"
                !status.configured -> "Sem chave: o backup está desligado."
                else -> "Chave configurada (${status.keyOrigin})."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (status != null && status.configured) {
            Text(
                "Uso: ${status.usedThisHour}/${status.hourlyLimit} nesta hora · ${status.usedToday}/${status.dailyLimit} hoje" +
                    (status.reportedRemainingHour?.let { " · a API informa $it restantes na hora" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
            status.circuitOpenUntil?.let { ate ->
                Text(
                    "Pausada por falhas ou limite até ${SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(ate))}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        OutlinedTextField(
            value = chave,
            onValueChange = { chave = it },
            label = { Text("Colar chave da PokéWallet") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                onSalvar(chave)
                chave = ""
            },
            enabled = chave.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar chave") }
        if (status?.keyOrigin == "Ajustes") {
            OutlinedButton(onClick = onRemover, modifier = Modifier.fillMaxWidth()) { Text("Remover chave dos Ajustes") }
        }
        TextButton(onClick = { uriHandler.openUri(POKEWALLET_URL) }) {
            Text("Dados de backup: PokéWallet (pokewallet.io)")
        }
    }
}

private const val POKEWALLET_URL = "https://pokewallet.io"
