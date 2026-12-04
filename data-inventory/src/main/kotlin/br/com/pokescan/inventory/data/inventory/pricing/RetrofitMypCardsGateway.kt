package br.com.pokescan.inventory.data.inventory.pricing

import android.util.Log
import br.com.pokescan.inventory.core.network.MypCardsApi
import br.com.pokescan.inventory.core.network.dto.MypProdutoDto
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceCalculator
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardCodes
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardsGateway
import br.com.pokescan.inventory.domain.inventory.pricing.MypLookup
import br.com.pokescan.inventory.domain.inventory.pricing.MypPrintingPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MypProduct
import kotlinx.coroutines.CancellationException
import retrofit2.Response
import java.util.Base64

/** [MypCardsGateway] sobre o Retrofit, com limite de requisições e uma nova tentativa após 429. */
class RetrofitMypCardsGateway(
    private val api: MypCardsApi,
    private val limiter: MypRateLimiter,
) : MypCardsGateway {

    override suspend fun productByCode(cardCode: String): MypLookup {
        val encoded = Base64.getEncoder().encodeToString(cardCode.toByteArray(Charsets.UTF_8))
        return lookup(ROUTE_CODE) { api.produtoPorCodigo(MypCardCodes.GAME, encoded) }
    }

    override suspend fun productById(internalCode: Long): MypLookup =
        lookup(ROUTE_PRODUCT) { api.produtoPorId(internalCode) }

    override suspend fun searchByName(name: String): List<MypProduct>? {
        val response = call(ROUTE_NAME) { api.buscarPorNome(MypCardCodes.GAME, name) } ?: return null
        if (!response.isSuccessful) {
            Log.w(TAG, "busca por nome: HTTP ${response.code()}")
            return null
        }
        return response.body()?.cards.orEmpty().map { it.toDomain() }
    }

    private suspend fun lookup(route: String, request: suspend () -> Response<MypProdutoDto>): MypLookup {
        val response = call(route, request) ?: return MypLookup.Failed("rede")
        return when {
            response.isSuccessful -> response.body()?.let { MypLookup.Found(it.toDomain()) }
                ?: MypLookup.Failed("resposta vazia")
            response.code() == 404 || response.code() == 400 -> MypLookup.NotFound
            else -> MypLookup.Failed("HTTP ${response.code()}")
        }
    }

    /** Executa com o limitador; em 429 espera a janela e tenta mais uma vez. `null` = falha de rede. */
    private suspend fun <T> call(route: String, request: suspend () -> Response<T>): Response<T>? {
        repeat(2) { attempt ->
            val response = try {
                limiter.withPermit(route) { request() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$route: ${e.javaClass.simpleName}")
                return null
            }
            if (response.code() != 429 || attempt == 1) return response
            Log.w(TAG, "$route: limite de requisições atingido, aguardando")
            limiter.penalize(route)
        }
        return null
    }

    private fun MypProdutoDto.toDomain() = MypProduct(
        internalCode = internalCode,
        cardCode = cardCode,
        editionCode = editionCode,
        minPrice = MarketPriceCalculator.parsePrice(minPrice),
        avgPrice = MarketPriceCalculator.parsePrice(avgPrice),
        prices = prices.mapNotNull { p ->
            MarketPriceCalculator.parsePrice(p.minPrice)?.let { MypPrintingPrice(p.language, p.printing, it) }
        },
        link = link,
    )

    private companion object {
        const val TAG = "PokeScanPrices"
        const val ROUTE_CODE = "precos"
        const val ROUTE_NAME = "carta"
        const val ROUTE_PRODUCT = "produto"
    }
}
