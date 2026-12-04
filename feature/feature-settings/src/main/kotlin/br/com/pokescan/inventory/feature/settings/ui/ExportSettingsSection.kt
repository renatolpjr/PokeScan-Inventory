package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.Icons
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.CsvEncoding
import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.CsvSeparator
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExportSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val opcoes = settingsRepository.observeExportSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportSettings())

    fun alterar(transform: (ExportSettings) -> ExportSettings) {
        viewModelScope.launch { settingsRepository.updateExportSettings(transform) }
    }
}

@Composable
internal fun ExportSection(
    opcoes: ExportSettings,
    exportando: Boolean,
    onAlterar: ((ExportSettings) -> ExportSettings) -> Unit,
    onExportar: () -> Unit,
) {
    Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(title = "Exportação CSV UPSERT (36 colunas)", icon = Icons.Outlined.FileDownload)

        Text("Conteúdo", style = MaterialTheme.typography.titleSmall)
        Opcao(
            "Completo: nome, coleção, sigla, número e raridade",
            opcoes.csvMode == CsvMode.COMPLETO,
        ) { onAlterar { it.copy(csvMode = CsvMode.COMPLETO) } }
        Opcao(
            "Enxuto: só SKU, estoque, preço e condição (para atualizar produtos já cadastrados)",
            opcoes.csvMode == CsvMode.ENXUTO,
        ) { onAlterar { it.copy(csvMode = CsvMode.ENXUTO) } }

        Text("Codificação", style = MaterialTheme.typography.titleSmall)
        Opcao("UTF-8 com BOM (Excel recente, Google Planilhas, lojas)", opcoes.csvEncoding == CsvEncoding.UTF8_BOM) {
            onAlterar { it.copy(csvEncoding = CsvEncoding.UTF8_BOM, csvIncludeBom = true) }
        }
        Opcao("UTF-8 sem BOM (importadores que rejeitam o BOM)", opcoes.csvEncoding == CsvEncoding.UTF8) {
            onAlterar { it.copy(csvEncoding = CsvEncoding.UTF8, csvIncludeBom = false) }
        }
        Opcao("Windows-1252 (Excel antigo e Bloco de Notas antigo)", opcoes.csvEncoding == CsvEncoding.WINDOWS_1252) {
            onAlterar { it.copy(csvEncoding = CsvEncoding.WINDOWS_1252, csvIncludeBom = false) }
        }

        Text("Separador", style = MaterialTheme.typography.titleSmall)
        Opcao("Vírgula (padrão da importação)", opcoes.csvSeparator == CsvSeparator.COMMA) {
            onAlterar { it.copy(csvSeparator = CsvSeparator.COMMA) }
        }
        Opcao("Ponto e vírgula (abrir direto no Excel em português)", opcoes.csvSeparator == CsvSeparator.SEMICOLON) {
            onAlterar { it.copy(csvSeparator = CsvSeparator.SEMICOLON) }
        }

        Button(onClick = onExportar, enabled = !exportando, modifier = Modifier.fillMaxWidth()) {
            Text(if (exportando) "Exportando..." else "Exportar CSV")
        }
    }
}

@Composable
private fun Opcao(rotulo: String, selecionada: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selecionada, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selecionada, onClick = null)
        Text(rotulo, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
