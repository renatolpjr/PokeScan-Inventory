package br.com.pokescan.inventory.feature.inventory.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import br.com.pokescan.inventory.core.designsystem.Spacing
import br.com.pokescan.inventory.core.designsystem.ZoomablePhotoViewer
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest

internal const val MENSAGEM_FOTO_GIRADA = "Foto girada e salva."
internal const val MENSAGEM_FOTO_GIRADA_COPIA =
    "Foto girada e salva numa cópia do app (a pasta foi escolhida só para leitura)."
internal const val ACAO_REPROCESSAR = "Reprocessar"

/**
 * Versão de cada foto alterada nesta execução do app. O Coil guarda a imagem decodificada na
 * memória pela URI; depois de girar o arquivo, a mesma URI precisa de outra chave de cache para a
 * miniatura (lista, revisão e detalhe) carregar a foto nova.
 */
internal object FotoRevisoes {
    private val revisoes = mutableStateMapOf<String, Int>()

    fun revisao(uri: String): Int = revisoes[uri] ?: 0

    fun marcarAlterada(uri: String) {
        revisoes[uri] = revisao(uri) + 1
    }
}

/** Foto tirada/importada (arquivo no aparelho), não a imagem da carta baixada da internet. */
internal fun String?.ehFotoLocal(): Boolean =
    !isNullOrBlank() && !startsWith("http://") && !startsWith("https://")

/** Modelo do Coil para a foto: com a revisão na chave de cache quando o arquivo foi alterado. */
@Composable
internal fun rememberFotoModel(model: Any?): Any? {
    val uri = model as? String
    val revisao = if (uri != null) FotoRevisoes.revisao(uri) else 0
    val context = LocalPlatformContext.current
    return remember(model, revisao, context) {
        if (uri == null || revisao == 0) {
            model
        } else {
            ImageRequest.Builder(context)
                .data(uri)
                .memoryCacheKey("$uri#giro$revisao")
                .build()
        }
    }
}

/**
 * Foto que abre o visualizador ao toque, com um selo de lupa no canto para indicar que amplia.
 * [contentScale] e [imagemModifier] valem para a foto pequena. Com [onSalvarGiro], fechar o
 * visualizador com a foto girada grava o giro no arquivo (graus no sentido horário).
 */
@Composable
internal fun FotoComAmpliar(
    model: Any?,
    descricao: String,
    modifier: Modifier = Modifier,
    imagemModifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    habilitado: Boolean = true,
    onSalvarGiro: ((Int) -> Unit)? = null,
) {
    var ampliada by rememberSaveable { mutableStateOf(false) }
    val foto = rememberFotoModel(model)
    Box(
        modifier = modifier.clickable(enabled = habilitado && model != null, onClickLabel = "Ampliar foto") { ampliada = true },
    ) {
        AsyncImage(
            model = foto,
            contentDescription = descricao,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize().then(imagemModifier),
        )
        if (habilitado && model != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.s),
            ) {
                Icon(
                    Icons.Filled.ZoomIn,
                    contentDescription = null,
                    modifier = Modifier.padding(6.dp).size(18.dp),
                )
            }
        }
    }
    if (ampliada) {
        FotoAmpliadaDialog(
            model = foto,
            descricao = descricao,
            onFechar = { ampliada = false },
            onSalvarGiro = onSalvarGiro,
        )
    }
}

/**
 * Foto da carta em tela cheia com zoom, arraste e giro de 90° ([ZoomablePhotoViewer]), aberta ao
 * tocar na foto do detalhe ou da revisão rápida. Com [onSalvarGiro], o giro é gravado no arquivo
 * ao fechar (ou pelo botão "Salvar giro"); sem ele, só a visualização gira.
 */
@Composable
internal fun FotoAmpliadaDialog(
    model: Any?,
    descricao: String,
    onFechar: () -> Unit,
    onSalvarGiro: ((Int) -> Unit)? = null,
) {
    ZoomablePhotoViewer(onClose = onFechar, onSaveRotation = onSalvarGiro) { modifier ->
        AsyncImage(
            model = model,
            contentDescription = descricao,
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
    }
}
