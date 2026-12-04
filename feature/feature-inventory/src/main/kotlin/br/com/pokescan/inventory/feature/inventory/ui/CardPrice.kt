package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.runtime.getValue
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.SectionHeader
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.tabular
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.domain.inventory.GetInventoryItemByIdUseCase
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceStatus
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class CardPriceUiState(
    val disponivel: Boolean = false,
    val buscando: Boolean = false,
    val preco: MarketPrice? = null,
)

/** Preço de mercado (MYP Cards) da carta aberta no detalhe. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CardPriceViewModel @Inject constructor(
    private val getInventoryItemByIdUseCase: GetInventoryItemByIdUseCase,
    private val marketPriceRepository: MarketPriceRepository,
    private val scheduler: PriceUpdateScheduler,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val itemId: String = checkNotNull(savedStateHandle["itemId"])
    private val chave = MutableStateFlow<Pair<String, String>?>(null)
    private val buscando = MutableStateFlow(false)

    /** Preço de venda aplicado ao item pelo botão "Atualizar preço" (null = nada aplicado). */
    private val _aplicado = eventChannel<Double?>()
    val aplicado = _aplicado.receiveAsFlow()

    /** Atualização em lote em andamento (mostra a barra de progresso). */
    val atualizacaoEmLote = scheduler.observeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PriceUpdateState())

    val uiState = combine(
        chave.flatMapLatest { k -> if (k == null) flowOf(null) else marketPriceRepository.observePrice(k.first, k.second) },
        chave,
        buscando,
    ) { preco, k, busy -> CardPriceUiState(disponivel = k != null, buscando = busy, preco = preco) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardPriceUiState())

    init {
        viewModelScope.launch {
            val item = getInventoryItemByIdUseCase.execute(itemId) ?: return@launch
            if (item.tcgdexId.isBlank() || item.tcgdexId == UNIDENTIFIED_ID) return@launch
            chave.value = item.tcgdexId to item.languageCode
        }
    }

    fun atualizar() {
        val k = chave.value ?: return
        if (buscando.value) return
        viewModelScope.launch {
            buscando.value = true
            try {
                // Busca o preço e grava no item o campo escolhido em Ajustes (mínimo, médio...).
                val valor = runCatching { marketPriceRepository.refreshForItem(itemId) }.getOrNull()
                _aplicado.send(valor)
            } finally {
                buscando.value = false
            }
        }
    }
}

/** Só o progresso da atualização de preços (separado do InventoryViewModel). */
@HiltViewModel
class PriceProgressViewModel @Inject constructor(
    scheduler: PriceUpdateScheduler,
) : ViewModel() {
    val estado = scheduler.observeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PriceUpdateState())
}

@Composable
internal fun PrecoMercadoCard(
    state: CardPriceUiState,
    onAtualizar: () -> Unit,
    atualizacaoEmLote: PriceUpdateState = PriceUpdateState(),
) {
    if (!state.disponivel) return
    val uriHandler = LocalUriHandler.current
    val preco = state.preco
    SectionCard {
        Column(modifier = Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            SectionHeader(title = "Preço de mercado (NM)", icon = Icons.Outlined.Sell)
            when {
                preco == null -> Text("Ainda não consultado.")
                preco.status == MarketPriceStatus.FOUND -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                        ValorPreco("Mínimo", preco.min, Modifier.weight(1f))
                        ValorPreco("Médio", preco.avg, Modifier.weight(1f))
                        ValorPreco("Máximo", preco.max, Modifier.weight(1f))
                    }
                    Text(
                        "Atualizado em ${formatarData(preco.fetchedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                preco.status == MarketPriceStatus.NOT_FOUND ->
                    Text("Carta não encontrada no MYP Cards (ou sem ofertas neste idioma).")
                else -> Text("Não foi possível consultar agora. Tente de novo mais tarde.")
            }
            if (atualizacaoEmLote.running) {
                PriceUpdateBanner(atualizacaoEmLote)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onAtualizar, enabled = !state.buscando, modifier = Modifier.weight(1f)) {
                    Text(if (state.buscando) "Consultando…" else "Atualizar preço")
                }
            }
            // Atribuição exigida pelos termos da API do MYP Cards.
            TextButton(onClick = { uriHandler.openUri(preco?.productUrl ?: MYP_CARDS_URL) }) {
                Text("Fonte: MYP Cards (mypcards.com)")
            }
        }
    }
}

/** Progresso da atualização de preços em segundo plano (Inventário e detalhe). */
@Composable
internal fun PriceUpdateBanner(estado: PriceUpdateState, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val fracao = estado.fraction
        if (fracao != null) {
            val animada by animateFloatAsState(fracao, label = "progresso-precos")
            LinearProgressIndicator(progress = { animada }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text(
            buildString {
                append("Atualizando preços")
                if (estado.total > 0) append(": ${estado.done} de ${estado.total}")
                estado.current?.let { append(" · $it") }
            },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ValorPreco(rotulo: String, valor: Double?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(rotulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor?.let(::formatarReais) ?: "—", style = MaterialTheme.typography.titleMedium.tabular)
    }
}

internal fun formatarReais(valor: Double): String =
    NumberFormat.getCurrencyInstance(Locale("pt", "BR")).format(valor)

private fun formatarData(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(millis))

private const val MYP_CARDS_URL = "https://mypcards.com"
