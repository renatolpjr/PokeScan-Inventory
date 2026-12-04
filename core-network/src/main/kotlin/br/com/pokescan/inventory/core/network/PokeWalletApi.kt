package br.com.pokescan.inventory.core.network

import br.com.pokescan.inventory.core.network.dto.PokeWalletCardDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSearchDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetDetailDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetListDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * PokéWallet (https://pokewallet.io/api-docs). Autenticação pelo cabeçalho `X-API-Key`
 * (colocado pelo [NetworkFactory.createPokeWalletApi]). Plano gratuito: 100 req/hora e
 * 1000 req/dia; a cota restante vem nos cabeçalhos `X-RateLimit-Remaining-Hour/Day`, por isso as
 * chamadas devolvem [Response]. Cada chamada conta 1, inclusive `GET /images/{id}`.
 */
interface PokeWalletApi {
    /** `q` aceita nome, sigla, número ou "sigla número" (ex.: "CRI 041"); 2 a 100 caracteres. */
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20,
    ): Response<PokeWalletSearchDto>

    @GET("cards/{id}")
    suspend fun getCard(@Path("id") id: String): Response<PokeWalletCardDto>

    /** Todas as coleções (≈860, todos os idiomas) numa única chamada, sem paginação. */
    @GET("sets")
    suspend fun getSets(): Response<PokeWalletSetListDto>

    /** Cartas de uma coleção pelo `set_id` (único); até 200 por página. */
    @GET("sets/{setId}")
    suspend fun getSet(
        @Path("setId") setId: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = MAX_SET_PAGE,
    ): Response<PokeWalletSetDetailDto>

    companion object {
        const val MAX_SET_PAGE = 200
    }
}
