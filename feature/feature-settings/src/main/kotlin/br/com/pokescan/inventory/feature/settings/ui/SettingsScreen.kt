package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.Icons
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import br.com.pokescan.inventory.core.designsystem.SectionCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import br.com.pokescan.inventory.core.model.RecognitionSettings
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.pokescan.inventory.domain.inventory.ExportInventoryCsvUseCase
import br.com.pokescan.inventory.domain.inventory.ManageFallbackApiKeyUseCase
import br.com.pokescan.inventory.domain.inventory.ObserveRecognitionSettingsUseCase
import br.com.pokescan.inventory.domain.inventory.UpdateRecognitionSettingsUseCase
import br.com.pokescan.inventory.core.designsystem.ObserveAsEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val fallbackAtivo: Boolean = false,
    val consentimentoAtivo: Boolean = false,
    /** Confiança mínima (%) para aprovar sozinha; abaixo vai para revisão. */
    val limiteAprovacao: Int = RecognitionSettings.DEFAULT_AUTO_APPROVE_THRESHOLD,
    val exportando: Boolean = false,
    val apiKeyConfigurada: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val observeRecognitionSettingsUseCase: ObserveRecognitionSettingsUseCase,
    private val updateRecognitionSettingsUseCase: UpdateRecognitionSettingsUseCase,
    private val exportInventoryCsvUseCase: ExportInventoryCsvUseCase,
    private val manageFallbackApiKeyUseCase: ManageFallbackApiKeyUseCase,
) : ViewModel() {

    /** Estado só da tela: limite enquanto o usuário arrasta e exportação em andamento. */
    private data class EstadoLocal(val limiteArrastando: Int? = null, val exportando: Boolean = false)

    private val local = MutableStateFlow(EstadoLocal())

    val uiState: StateFlow<SettingsUiState> = combine(
        manageFallbackApiKeyUseCase.observeHasKey(),
        observeRecognitionSettingsUseCase.execute(),
        local,
    ) { hasKey, settings, tela ->
        SettingsUiState(
            fallbackAtivo = settings.lowConfidenceFallbackEnabled,
            consentimentoAtivo = settings.lowConfidenceFallbackConsent,
            limiteAprovacao = tela.limiteArrastando ?: settings.autoApproveThreshold,
            exportando = tela.exportando,
            apiKeyConfigurada = hasKey,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private val _eventos = Channel<String>(Channel.BUFFERED)
    val eventos = _eventos.receiveAsFlow()

    fun salvarApiKey(apiKey: String) {
        viewModelScope.launch {
            manageFallbackApiKeyUseCase.save(apiKey)
                .onSuccess { _eventos.send("API key salva com criptografia no aparelho.") }
                .onFailure { _eventos.send("Não foi possível salvar a API key: ${it.message ?: "erro desconhecido"}") }
        }
    }

    fun removerApiKey() {
        viewModelScope.launch {
            manageFallbackApiKeyUseCase.clear()
                .onSuccess { _eventos.send("API key removida.") }
                .onFailure { _eventos.send("Falha ao remover API key.") }
        }
    }

    fun alternarFallback(ativo: Boolean) {
        viewModelScope.launch {
            val consentimento = if (ativo) uiState.value.consentimentoAtivo else false
            updateRecognitionSettingsUseCase.execute(enableFallback = ativo, enableConsent = consentimento)
            if (!ativo) _eventos.send("Fallback desligado. Consentimento foi desativado automaticamente.")
        }
    }

    /** Enquanto arrasta: só a tela. */
    fun moverLimite(valor: Int) = local.update { it.copy(limiteArrastando = RecognitionSettings.clampThreshold(valor)) }

    /** Ao soltar: grava (vale para as próximas fotos e reprocessamentos). */
    fun salvarLimite() {
        val valor = uiState.value.limiteAprovacao
        viewModelScope.launch {
            updateRecognitionSettingsUseCase.setAutoApproveThreshold(valor)
            local.update { it.copy(limiteArrastando = null) }
            _eventos.send("Aprovação automática a partir de $valor%. Abaixo disso a carta vai para revisão.")
        }
    }

    fun alternarConsentimento(ativo: Boolean) {
        if (!uiState.value.fallbackAtivo && ativo) {
            viewModelScope.launch { _eventos.send("Ative o fallback antes de registrar consentimento LGPD.") }
            return
        }
        viewModelScope.launch {
            updateRecognitionSettingsUseCase.execute(
                enableFallback = uiState.value.fallbackAtivo,
                enableConsent = ativo,
            )
        }
    }

    fun nomeSugeridoCsv(): String = exportInventoryCsvUseCase.suggestedFileName()

    fun exportarCsv(destinoUri: String) {
        viewModelScope.launch {
            local.update { it.copy(exportando = true) }
            val resultado = exportInventoryCsvUseCase.execute(destinoUri)
            local.update { it.copy(exportando = false) }
            resultado.onSuccess { path ->
                _eventos.send("CSV exportado: $path")
            }.onFailure {
                _eventos.send("Falha ao exportar CSV: ${it.message ?: "erro desconhecido"}")
            }
        }
    }
}

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
    pricingViewModel: PricingSettingsViewModel = hiltViewModel(),
    exportViewModel: ExportSettingsViewModel = hiltViewModel(),
    photoViewModel: PhotoSettingsViewModel = hiltViewModel(),
    onOpenLogs: () -> Unit = {},
) {
    val opcoesCsv by exportViewModel.opcoes.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokenConfigurado by pricingViewModel.tokenConfigurado.collectAsStateWithLifecycle()
    val atualizacao by pricingViewModel.atualizacao.collectAsStateWithLifecycle()
    val precoNoCsv by pricingViewModel.precoNoCsv.collectAsStateWithLifecycle()
    val validadePrecos by pricingViewModel.validadeHoras.collectAsStateWithLifecycle()
    val organizarFotos by photoViewModel.organizarAtivo.collectAsStateWithLifecycle()
    val organizandoFotos by photoViewModel.organizando.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // O usuário escolhe onde salvar (Downloads, Drive...): filesDir não é acessível a ele.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> if (uri != null) viewModel.exportarCsv(uri.toString()) }

    ObserveAsEvents(viewModel.eventos) { msg -> snackbar.showSnackbar(msg) }
    ObserveAsEvents(pricingViewModel.eventos) { msg -> snackbar.showSnackbar(msg) }
    ObserveAsEvents(photoViewModel.eventos) { msg -> snackbar.showSnackbar(msg) }

    Scaffold(snackbarHost = { SnackbarHost(hostState = snackbar) }) { padding ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Campos de chave/token: com o teclado aberto, a rolagem alcança o campo.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(
                "Ajustes",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = Spacing.xs, bottom = Spacing.xs),
            )
            SectionCard {
                Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    SectionHeader(title = "Reconhecimento", icon = Icons.Outlined.CenterFocusStrong)
                    Text(
                        "Aprovar sozinha a partir de ${state.limiteAprovacao}% de confiança",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Slider(
                        value = state.limiteAprovacao.toFloat(),
                        onValueChange = { viewModel.moverLimite((it / 5).roundToInt() * 5) },
                        onValueChangeFinished = viewModel::salvarLimite,
                        valueRange = RecognitionSettings.MIN_AUTO_APPROVE_THRESHOLD.toFloat()..
                            RecognitionSettings.MAX_AUTO_APPROVE_THRESHOLD.toFloat(),
                        steps = (RecognitionSettings.MAX_AUTO_APPROVE_THRESHOLD - RecognitionSettings.MIN_AUTO_APPROVE_THRESHOLD) / 5 - 1,
                    )
                    Text(
                        "Abaixo disso a carta vai para revisão. Cartas reconhecidas só pelo número " +
                            "(sem sigla nem nome confirmando) sempre vão para revisão.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            SectionCard {
                PhotoOrganizationSection(
                    ativo = organizarFotos,
                    organizando = organizandoFotos,
                    onAlternar = photoViewModel::alternar,
                    onOrganizarAgora = photoViewModel::organizarAgora,
                )
            }

            SectionCard {
                Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    SectionHeader(title = "Privacidade e LGPD", icon = Icons.Outlined.Shield)
                    Text(
                        "Quando o fallback de baixa confiança está ligado e consentido, imagens de baixa confiança podem ser enviadas para serviço externo de visão generativa. " +
                            "Sem esse consentimento, o reconhecimento permanece local no aparelho.",
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    LinhaSwitch(
                        titulo = "Ativar fallback de visão generativa",
                        ativo = state.fallbackAtivo,
                        onToggle = viewModel::alternarFallback,
                    )
                    LinhaSwitch(
                        titulo = "Registrar consentimento LGPD",
                        ativo = state.consentimentoAtivo,
                        onToggle = viewModel::alternarConsentimento,
                    )
                }
            }

            SectionCard {
                ApiKeySection(
                    configurada = state.apiKeyConfigurada,
                    onSalvar = viewModel::salvarApiKey,
                    onRemover = viewModel::removerApiKey,
                )
            }

            SectionCard {
                PricingSection(
                    tokenConfigurado = tokenConfigurado,
                    atualizacao = atualizacao,
                    precoNoCsv = precoNoCsv,
                    onSalvarToken = pricingViewModel::salvarToken,
                    onRemoverToken = pricingViewModel::removerToken,
                    onAtualizarTodos = pricingViewModel::atualizarTodos,
                    onEscolherPrecoNoCsv = pricingViewModel::escolherPrecoNoCsv,
                    validadeHoras = validadePrecos,
                    onEscolherValidade = pricingViewModel::escolherValidade,
                )
            }

            SectionCard {
                CardDataSourcesSection(onMensagem = { msg -> snackbar.showSnackbar(msg) })
            }

            SectionCard {
                ExportSection(
                    opcoes = opcoesCsv,
                    exportando = state.exportando,
                    onAlterar = exportViewModel::alterar,
                    onExportar = { exportLauncher.launch(viewModel.nomeSugeridoCsv()) },
                )
            }

            SectionCard {
                Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    SectionHeader(title = "Registros", icon = Icons.Outlined.ReceiptLong)
                    Text(
                        "Histórico de preços, dados das cartas, reconhecimento, catálogo e exportação, " +
                            "com filtros e pesquisa.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
                        Text("Ver registros")
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiKeySection(
    configurada: Boolean,
    onSalvar: (String) -> Unit,
    onRemover: () -> Unit,
) {
    // remember (não rememberSaveable): a API key não deve ir para o estado salvo da Activity.
    var chave by remember { mutableStateOf("") }
    Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(title = "API key do Gemini (opcional)", icon = Icons.Outlined.Key)
        Text(
            if (configurada) {
                "Chave configurada e armazenada com criptografia (Android Keystore)."
            } else {
                "Nenhuma chave configurada. O fallback generativo só funciona com uma chave."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = chave,
            onValueChange = { chave = it },
            label = { Text("Colar API key") },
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
        if (configurada) {
            OutlinedButton(onClick = onRemover, modifier = Modifier.fillMaxWidth()) {
                Text("Remover chave")
            }
        }
    }
}

@Composable
internal fun LinhaSwitch(
    titulo: String,
    ativo: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    // A linha inteira é o alvo de toque e o leitor de tela anuncia título + estado juntos.
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = ativo, role = Role.Switch, onValueChange = onToggle),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(titulo, modifier = Modifier.weight(1f))
        Switch(
            checked = ativo,
            onCheckedChange = null,
        )
    }
}
