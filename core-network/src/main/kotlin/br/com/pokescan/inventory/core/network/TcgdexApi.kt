package br.com.pokescan.inventory.core.network

import br.com.pokescan.inventory.core.network.dto.CardDetalheDto
import br.com.pokescan.inventory.core.network.dto.CardResumoDto
import br.com.pokescan.inventory.core.network.dto.SetDetalheDto
import br.com.pokescan.inventory.core.network.dto.SetResumoDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface TcgdexApi {
    @GET("v2/{lang}/sets")
    suspend fun getSets(@Path("lang") lang: String): List<SetResumoDto>

    @GET("v2/{lang}/sets/{setId}")
    suspend fun getSetDetail(
        @Path("lang") lang: String,
        @Path("setId") setId: String,
    ): SetDetalheDto

    @GET("v2/{lang}/cards/{cardId}")
    suspend fun getCardDetail(
        @Path("lang") lang: String,
        @Path("cardId") cardId: String,
    ): CardDetalheDto

    @GET("v2/{lang}/cards")
    suspend fun getCardsBySet(
        @Path("lang") lang: String,
        @Query("set") setId: String,
    ): List<CardResumoDto>
}
