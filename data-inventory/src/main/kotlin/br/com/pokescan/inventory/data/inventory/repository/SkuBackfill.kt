package br.com.pokescan.inventory.data.inventory.repository

import android.util.Log
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.inventory.NormalizeSkusUseCase
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Na abertura do app: SKU dos itens aprovados/revisados de acordo com os dados da carta
 * ([NormalizeSkusUseCase]). Idempotente; o resultado vai para Ajustes → Registros (Sistema).
 */
@Singleton
class SkuBackfill @Inject constructor(
    private val normalizeSkus: NormalizeSkusUseCase,
    private val logger: AppLogger,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val mutex = Mutex()

    suspend fun run(): NormalizeSkusUseCase.Summary = mutex.withLock {
        withContext(ioDispatcher) { normalizeSkus.execute() }
    }

    /** Nunca lança: falha aqui não pode impedir a abertura do app. */
    suspend fun runSafely() {
        try {
            val summary = run()
            if (summary.ajustados + summary.somados > 0) {
                Log.i(TAG, "SKUs: ${summary.ajustados} ajustados, ${summary.somados} somados")
                logger.log(
                    LogLevel.INFO, LogType.SISTEMA, "SKU de acordo com a carta",
                    "SKU ajustado em ${summary.ajustados} cartas; ${summary.somados} somadas a uma cópia igual do mesmo lote",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao ajustar SKUs: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "PokeScanSku"
    }
}
