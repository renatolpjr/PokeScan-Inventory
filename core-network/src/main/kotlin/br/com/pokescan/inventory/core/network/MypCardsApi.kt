package br.com.pokescan.inventory.core.network

import br.com.pokescan.inventory.core.network.dto.MypBuscaDto
import br.com.pokescan.inventory.core.network.dto.MypProdutoDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * API pública do MYP Cards (https://mypcards.github.io/mypcards-api/), base
 * `https://mypcards.com/api/v1/`. Sem token: 10 requisições por minuto por rota; com o header
 * `X-Api-Token`: 60. Os preços vêm em BRL, como texto ("15.00").
 *
 * As funções devolvem [Response] porque 404 (`card_not_found`) é uma resposta esperada
 * durante as tentativas de formato do código.
 */
interface MypCardsApi {

    /** [codigoBase64] = código da carta (ex.: `pokemon_cri_041/086`) em Base64 padrão. */
    @GET("{jogo}/precos/{codigo}")
    suspend fun produtoPorCodigo(
        @Path("jogo") jogo: String,
        @Path("codigo") codigoBase64: String,
    ): Response<MypProdutoDto>

    /** Nome exato, em português ou inglês. Sem resultado = 200 com lista vazia. */
    @GET("{jogo}/carta/{nome}")
    suspend fun buscarPorNome(
        @Path("jogo") jogo: String,
        @Path("nome") nome: String,
    ): Response<MypBuscaDto>

    @GET("produto/{id}")
    suspend fun produtoPorId(@Path("id") id: Long): Response<MypProdutoDto>
}
