package br.com.pokescan.inventory.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Coleta eventos únicos do ViewModel (snackbar, navegação) só com a tela visível.
 *
 * Use com um `Channel(Channel.BUFFERED).receiveAsFlow()` no ViewModel: o evento emitido com a
 * tela parada (rotação, app em segundo plano) fica guardado e é entregue quando ela volta, em vez
 * de se perder como num `MutableSharedFlow` sem buffer.
 */
@Composable
fun <T> ObserveAsEvents(events: Flow<T>, vararg keys: Any?, onEvent: suspend (T) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnEvent = rememberUpdatedState(onEvent)
    LaunchedEffect(events, lifecycleOwner, *keys) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main.immediate) {
                events.collect { currentOnEvent.value(it) }
            }
        }
    }
}
