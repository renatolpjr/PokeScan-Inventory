package br.com.pokescan.inventory.data.inventory.logging

import br.com.pokescan.inventory.core.common.ApplicationScope
import kotlinx.coroutines.CoroutineDispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.network.HttpCallLog
import br.com.pokescan.inventory.core.network.HttpCallLogInterceptor
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Grava cada chamada HTTP aos serviços externos (MYP Cards, PokéWallet, TCGdex) em Ajustes →
 * Registros, com requisição, resposta (até 4 KB) e tempo. Grava fora da thread da chamada.
 */
@Singleton
class HttpCallRecorder @Inject constructor(
    private val logger: AppLogger,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    fun interceptor(service: String): HttpCallLogInterceptor =
        HttpCallLogInterceptor(service = service) { call -> record(call) }

    private fun record(call: HttpCallLog) {
        val status = call.status
        val level = when {
            status == null || status >= 500 -> LogLevel.ERRO
            status == 404 -> LogLevel.INFO // código não existe: esperado nas variações do MYP
            !call.success -> LogLevel.AVISO
            else -> LogLevel.INFO
        }
        scope.launch(ioDispatcher) {
            logger.log(
                level = level,
                type = typeOf(call),
                title = call.service,
                message = call.summary(),
                detail = call.detail(),
            )
        }
    }

    private fun typeOf(call: HttpCallLog): LogType = when {
        call.service == MYP -> LogType.PRECO
        call.service == POKEWALLET && call.shortPath.startsWith("sets") -> LogType.CATALOGO
        else -> LogType.DADOS_CARTA
    }

    companion object {
        const val MYP = "MYP Cards"
        const val POKEWALLET = "PokéWallet"
        const val TCGDEX = "TCGdex"
    }
}
