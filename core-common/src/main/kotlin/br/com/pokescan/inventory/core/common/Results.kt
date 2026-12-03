package br.com.pokescan.inventory.core.common

import kotlin.coroutines.cancellation.CancellationException

/**
 * Igual a [runCatching], mas relança [CancellationException]: engolir o cancelamento
 * impede que uma pausa/cancelamento de coroutine (ex.: pausar o lote) interrompa o trabalho.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
