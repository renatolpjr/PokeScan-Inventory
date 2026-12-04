package br.com.pokescan.inventory.feature.settings.ui

import androidx.compose.material.icons.outlined.Sell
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.core.model.MarketPriceField
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardsTokenRepository
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PricingSettingsViewModel @Inject constructor(
    private val tokenRepository: MypCardsTokenRepository,
    private val scheduler: PriceUpdateScheduler,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val tokenConfigurado = tokenRepository.observeHasToken()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val atualizacao = scheduler.observeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PriceUpdateState())
    val precoNoCsv = settingsRepository.observeCsvMarketPrice()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MarketPriceField.AVG)

    private val _eventos = Channel<String>(Channel.BUFFERED)
    val eventos = _eventos.receiveAsFlow()

    fun salvarToken(token: String) {
        viewModelScope.launch {
            runCatching { tokenRepository.save(token) }
                .onSuccess { _eventos.send("Token do MYP Cards salvo com criptografia.") }
                .onFailure { _eventos.send("Não foi possível salvar o token.") }
        }
    }

    fun removerToken() {
        viewModelScope.launch {
            runCatching { tokenRepository.clear() }
            _eventos.send("Token do MYP Cards removido.")
        }
    }

    fun atualizarTodos() {
        scheduler.updateInventoryPrices(force = true)
        viewModelScope.launch { _eventos.send("Atualizando os preços do inventário em segundo plano.") }
    }

    fun escolherPrecoNoCsv(campo: MarketPriceField) {
        viewModelScope.launch { settingsRepository.setCsvMarketPrice(campo) }
    }

    val validadeHoras = settingsRepository.observePriceMaxAgeHours()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 24)

    fun escolherValidade(horas: Int) {
        viewModelScope.launch { settingsRepository.setPriceMaxAgeHours(horas) }
    }
}

@Composable
internal fun PricingSection(
    tokenConfigurado: Boolean,
    atualizacao: PriceUpdateState,
    precoNoCsv: MarketPriceField,
    onSalvarToken: (String) -> Unit,
    onRemoverToken: () -> Unit,
    onAtualizarTodos: () -> Unit,
    onEscolherPrecoNoCsv: (MarketPriceField) -> Unit,
    validadeHoras: Int = 24,
    onEscolherValidade: (Int) -> Unit = {},
) {
    // remember (não rememberSaveable): o token não deve ir para o estado salvo da Activity.
    var token by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current
    Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(title = "Preços (MYP Cards)", icon = Icons.Outlined.Sell)
        Text(
            "Mínimo, médio e máximo em reais, buscados no MYP Cards para cada carta identificada. " +
                "Cartas novas são consultadas automaticamente depois do reconhecimento; depois da validade " +
                "escolhida abaixo, a próxima atualização busca de novo.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(
            onClick = onAtualizarTodos,
            enabled = !atualizacao.running,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (atualizacao.running) "Atualizando preços…" else "Atualizar preços de todo o inventário")
        }
        if (atualizacao.running) {
            PriceUpdateProgress(atualizacao)
        }

        Text("Preço de venda preenchido com", style = MaterialTheme.typography.titleSmall)
        Text(
            "Vale para a atualização do inventário, para o botão \"Atualizar preço\" da carta e para o CSV. " +
                "Preço digitado à mão não é sobrescrito pela atualização em lote.",
            style = MaterialTheme.typography.bodySmall,
        )
        listOf(
            MarketPriceField.AVG to "Médio do MYP",
            MarketPriceField.MIN to "Mínimo do MYP",
            MarketPriceField.MAX to "Máximo do MYP",
            MarketPriceField.NONE to "Deixar vazio",
        ).forEach { (campo, rotulo) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = precoNoCsv == campo, role = Role.RadioButton) { onEscolherPrecoNoCsv(campo) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = precoNoCsv == campo, onClick = null)
                Text(rotulo, modifier = Modifier.padding(start = 8.dp))
            }
        }

        Text("Validade dos preços", style = MaterialTheme.typography.titleSmall)
        listOf(12 to "12 horas", 24 to "24 horas", 168 to "7 dias").forEach { (horas, rotulo) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = validadeHoras == horas, role = Role.RadioButton) { onEscolherValidade(horas) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = validadeHoras == horas, onClick = null)
                Text(rotulo, modifier = Modifier.padding(start = 8.dp))
            }
        }

        Text("Token da API (opcional)", style = MaterialTheme.typography.titleSmall)
        Text(
            if (tokenConfigurado) {
                "Token configurado: até 60 consultas por minuto."
            } else {
                "Sem token: 10 consultas por minuto (um inventário grande leva alguns minutos). " +
                    "O token é pedido em mypcards.com/acesso-api."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Colar token do MYP Cards") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                onSalvarToken(token)
                token = ""
            },
            enabled = token.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar token") }
        if (tokenConfigurado) {
            OutlinedButton(onClick = onRemoverToken, modifier = Modifier.fillMaxWidth()) { Text("Remover token") }
        }
        TextButton(onClick = { uriHandler.openUri(MYP_CARDS_URL) }) {
            Text("Dados de preço: MYP Cards (mypcards.com)")
        }
    }
}

/** Barra de progresso da atualização de preços em segundo plano. */
@Composable
internal fun PriceUpdateProgress(estado: PriceUpdateState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val fracao = estado.fraction
        if (fracao != null) {
            LinearProgressIndicator(progress = { fracao }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text(
            buildString {
                if (estado.total > 0) append("${estado.done} de ${estado.total} cartas") else append("Preparando…")
                estado.current?.let { append(" · consultando $it") }
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

const val MYP_CARDS_URL = "https://mypcards.com"
