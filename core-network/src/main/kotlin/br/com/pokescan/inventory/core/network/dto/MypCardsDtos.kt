package br.com.pokescan.inventory.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MypProdutoDto(
    @SerialName("internal_code") val internalCode: Long,
    @SerialName("card_code") val cardCode: String,
    @SerialName("edition_code") val editionCode: String? = null,
    @SerialName("name_pt") val namePt: String? = null,
    @SerialName("name_en") val nameEn: String? = null,
    @SerialName("min_price") val minPrice: String? = null,
    @SerialName("avg_price") val avgPrice: String? = null,
    val prices: List<MypPrecoImpressaoDto> = emptyList(),
    val link: String? = null,
)

@Serializable
data class MypPrecoImpressaoDto(
    val language: String,
    val printing: String,
    @SerialName("min_price") val minPrice: String? = null,
)

@Serializable
data class MypBuscaDto(
    val cards: List<MypProdutoDto> = emptyList(),
)
