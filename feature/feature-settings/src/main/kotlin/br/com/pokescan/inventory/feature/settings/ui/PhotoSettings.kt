package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.ThemePreviews
import br.com.pokescan.inventory.core.designsystem.PokeScanTheme
import br.com.pokescan.inventory.domain.inventory.photos.ManagePhotoOrganizationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ajustes → "Fotos": organizar as fotos reconhecidas em Imagens/PokeScan/<lote>/<SKU>.jpg. */
@HiltViewModel
class PhotoSettingsViewModel @Inject constructor(
    private val managePhotoOrganization: ManagePhotoOrganizationUseCase,
) : ViewModel() {

    val organizarAtivo: StateFlow<Boolean> = managePhotoOrganization.observeEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _organizando = MutableStateFlow(false)
    val organizando: StateFlow<Boolean> = _organizando.asStateFlow()

    private val _eventos = Channel<String>(Channel.BUFFERED)
    val eventos = _eventos.receiveAsFlow()

    fun alternar(ativo: Boolean) = executar {
        val movidas = managePhotoOrganization.setEnabled(ativo)
        if (ativo) mensagem(movidas) else "Fotos novas ficam onde foram salvas; as já organizadas continuam em Imagens/PokeScan."
    }

    fun organizarAgora() = executar { mensagem(managePhotoOrganization.organizeNow()) }

    private fun executar(acao: suspend () -> String) {
        if (_organizando.value) return
        viewModelScope.launch {
            _organizando.value = true
            try {
                _eventos.send(acao())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _eventos.send("Não foi possível organizar as fotos: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _organizando.value = false
            }
        }
    }

    private fun mensagem(movidas: Int): String = when (movidas) {
        0 -> "As fotos das cartas reconhecidas já estão na pasta do lote."
        1 -> "1 foto levada para Imagens/PokeScan com o SKU no nome."
        else -> "$movidas fotos levadas para Imagens/PokeScan com o SKU no nome."
    }
}

@Composable
internal fun PhotoOrganizationSection(
    ativo: Boolean,
    organizando: Boolean,
    onAlternar: (Boolean) -> Unit,
    onOrganizarAgora: () -> Unit,
) {
    Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(title = "Fotos", icon = Icons.Outlined.PhotoLibrary)
        LinhaSwitch(
            titulo = "Organizar fotos na pasta do lote",
            ativo = ativo,
            onToggle = onAlternar,
        )
        Text(
            "Depois do reconhecimento (ou da confirmação na revisão), a foto vai para " +
                "Imagens/PokeScan/<lote> com o SKU da carta no nome, ex.: SV01-001-PT-NRM-NM.jpg. " +
                "Fotos da câmera são movidas; fotos importadas são copiadas e o original fica onde estava.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (ativo) {
            OutlinedButton(
                onClick = onOrganizarAgora,
                enabled = !organizando,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (organizando) "Organizando…" else "Organizar fotos agora") }
        }
    }
}

@ThemePreviews
@Composable
private fun PhotoOrganizationSectionPreview() {
    PokeScanTheme(dynamicColor = false) {
        SectionCard {
            PhotoOrganizationSection(ativo = true, organizando = false, onAlternar = {}, onOrganizarAgora = {})
        }
    }
}
