package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.SetSuggestion
import coil3.compose.AsyncImage

/** Botão discreto de reprocessar a foto (só o ícone). */
@Composable
internal fun BotaoReprocessar(reprocessando: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, enabled = !reprocessando, modifier = modifier) {
        if (reprocessando) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = "Reprocessar foto",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * "Coleção": texto livre com sugestões do catálogo do idioma da carta a partir do 3º caractere
 * (nome, sigla e fonte). Escolher uma sugestão já procura a carta pelo número.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CampoColecao(
    valor: String,
    sugestoes: List<SetSuggestion>,
    onValueChange: (String) -> Unit,
    onEscolher: (SetSuggestion) -> Unit,
    onFechar: () -> Unit,
) {
    ExposedDropdownMenuBox(
        expanded = sugestoes.isNotEmpty(),
        onExpandedChange = { aberto -> if (!aberto) onFechar() },
    ) {
        OutlinedTextField(
            value = valor,
            onValueChange = onValueChange,
            label = { Text("Coleção") },
            placeholder = { Text("Nome ou sigla (ex.: Caos, CRI, 30thC)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(
            expanded = sugestoes.isNotEmpty(),
            onDismissRequest = onFechar,
        ) {
            sugestoes.forEach { sugestao ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(sugestao.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    sugestao.printedTotal?.let { "$it cartas" },
                                    sugestao.origin,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = { onEscolher(sugestao) },
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
}

/** "Número da carta" completo ("036/103"); ao digitar, procura a carta e preenche o resto. */
@Composable
internal fun CampoNumero(
    valor: String,
    buscando: Boolean,
    aviso: String?,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = onValueChange,
        label = { Text("Número da carta") },
        placeholder = { Text("036/103") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        supportingText = aviso?.let { { Text(it) } },
        isError = aviso != null,
        trailingIcon = if (buscando) {
            { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(4.dp))
}

/** Mais de uma carta com o número digitado (impressões ou coleções diferentes): toque para escolher. */
@Composable
internal fun EscolherCartaDialog(
    opcoes: List<CardMatch>,
    onEscolher: (CardMatch) -> Unit,
    onCancelar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Qual destas é a carta?") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(opcoes, key = { it.tcgdexId }) { carta ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEscolher(carta) }
                            .padding(vertical = 4.dp),
                    ) {
                        AsyncImage(
                            model = carta.imageUrl,
                            contentDescription = "Carta ${carta.name}",
                            modifier = Modifier.width(48.dp).height(67.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(carta.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(carta.setCode, carta.fullNumber).joinToString(" "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                listOfNotNull(carta.setName, carta.rarity).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } },
    )
}
