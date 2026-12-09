package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import br.com.pokescan.inventory.core.designsystem.SectionCard
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.domain.inventory.CardMatch
import coil3.compose.AsyncImage

/** Uma carta possível no carrossel (candidata da revisão ou opção da busca pelo número). */
@Immutable
internal data class OpcaoCartaUi(
    val id: String,
    val nome: String,
    /** "079/071 · Cyber Judge · AR". */
    val detalhe: String,
    val imagemUrl: String?,
)

internal fun CandidatoRapidoUi.toOpcao() = OpcaoCartaUi(
    id = tcgdexId,
    nome = nome,
    detalhe = listOfNotNull(numeroColecao.ifBlank { null }, colecao).joinToString(" · "),
    imagemUrl = imagemUrl,
)

internal fun CardMatch.toOpcao() = OpcaoCartaUi(
    id = tcgdexId,
    nome = name,
    detalhe = listOfNotNull(listOfNotNull(setCode, fullNumber).joinToString(" "), setName, rarity?.ifBlank { null })
        .joinToString(" · "),
    imagemUrl = imageUrl,
)

/**
 * Cartas possíveis lado a lado, com rolagem horizontal que para em cada carta. Com mais de 3
 * opções, um aviso diz quantas são, para ninguém achar que só existem as que cabem na tela.
 */
@Composable
internal fun CarrosselCartas(
    opcoes: List<OpcaoCartaUi>,
    onEscolher: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    larguraCarta: Dp = 120.dp,
    descricaoImagem: (OpcaoCartaUi) -> String = { "Candidata ${it.nome}" },
) {
    val listState = rememberLazyListState()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (opcoes.size > CARTAS_VISIVEIS) {
            Text(
                "${opcoes.size} opções · deslize para ver todas",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(contentPadding).testTag(CARROSSEL_CONTADOR_TAG),
            )
        }
        LazyRow(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().testTag(CARROSSEL_CARTAS_TAG),
        ) {
            items(opcoes, key = { it.id }) { opcao ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .width(larguraCarta)
                        .clip(MaterialTheme.shapes.large)
                        .clickable(onClickLabel = "Escolher esta carta") { onEscolher(opcao.id) },
                ) {
                    Column(modifier = Modifier.padding(Spacing.s), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        AsyncImage(
                            model = opcao.imagemUrl,
                            contentDescription = descricaoImagem(opcao),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(63f / 88f)
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Text(opcao.nome, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            opcao.detalhe,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Escolha da carta no detalhe (edição manual), logo acima de "Dados da carta": mais de uma carta
 * com o número digitado. Tocar escolhe; "Agora não" dispensa.
 */
@Composable
internal fun EscolhaDeCartaCard(
    opcoes: List<CardMatch>,
    onEscolher: (CardMatch) -> Unit,
    onDispensar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(modifier = modifier.testTag(ESCOLHA_DE_CARTA_TAG), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(modifier = Modifier.padding(vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s),
            ) {
                Text(
                    "Qual destas é a carta?",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDispensar) { Text("Agora não") }
            }
            CarrosselCartas(
                opcoes = opcoes.map { it.toOpcao() },
                onEscolher = { id -> opcoes.firstOrNull { it.tcgdexId == id }?.let(onEscolher) },
                contentPadding = PaddingValues(horizontal = Spacing.l),
                larguraCarta = 112.dp,
                descricaoImagem = { "Carta ${it.nome}" },
            )
        }
    }
}

private const val CARTAS_VISIVEIS = 3
internal const val CARROSSEL_CARTAS_TAG = "carrossel_cartas"
internal const val CARROSSEL_CONTADOR_TAG = "carrossel_contador"
internal const val ESCOLHA_DE_CARTA_TAG = "escolha_de_carta"
