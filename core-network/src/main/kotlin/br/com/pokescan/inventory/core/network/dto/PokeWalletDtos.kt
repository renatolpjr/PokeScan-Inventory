package br.com.pokescan.inventory.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Respostas da PokéWallet (https://pokewallet.io/api-docs), só com os campos que o app usa.
 * Conferido numa chamada real em 04/12/2026: `GET /search?q=CRI%20041`.
 */
@Serializable
data class PokeWalletSearchDto(
    val query: String? = null,
    val results: List<PokeWalletCardDto> = emptyList(),
)

@Serializable
data class PokeWalletCardDto(
    val id: String,
    @SerialName("card_info") val cardInfo: PokeWalletCardInfoDto = PokeWalletCardInfoDto(),
    val images: PokeWalletImagesDto? = null,
)

@Serializable
data class PokeWalletCardInfoDto(
    /** Ex.: "Gourgeist ex - 041/086" (o número vem junto no nome). */
    val name: String? = null,
    @SerialName("clean_name") val cleanName: String? = null,
    @SerialName("set_name") val setName: String? = null,
    /** Sigla ("CRI", "SV5a"); às vezes o id numérico do grupo, às vezes null. */
    @SerialName("set_code") val setCode: String? = null,
    @SerialName("set_id") val setId: String? = null,
    /** "041/086", "106"... null em produtos selados. */
    @SerialName("card_number") val cardNumber: String? = null,
    val rarity: String? = null,
    @SerialName("card_type") val cardType: String? = null,
    /** Número como texto ("270.0"). */
    val hp: String? = null,
    val attacks: List<String>? = null,
    /** "card" ou "sealed". */
    @SerialName("product_type") val productType: String? = null,
)

@Serializable
data class PokeWalletImagesDto(
    val languages: List<String> = emptyList(),
)

/** `GET /sets` (conferido em 04/12/2026: 859 coleções; `language` = eng, jap, chn, che). */
@Serializable
data class PokeWalletSetListDto(
    val data: List<PokeWalletSetDto> = emptyList(),
    val total: Int? = null,
)

@Serializable
data class PokeWalletSetDto(
    val name: String,
    @SerialName("set_code") val setCode: String? = null,
    /** Id único do grupo; as coleções chinesas têm ids negativos ("-38"). */
    @SerialName("set_id") val setId: String,
    /** Impressões (inclui variantes; sem selados). */
    @SerialName("card_count") val cardCount: Int? = null,
    /** Números de colecionador distintos. */
    @SerialName("number_count") val numberCount: Int? = null,
    val language: String? = null,
    /** Texto livre: "27th October, 2023", "6 February 2026"... */
    @SerialName("release_date") val releaseDate: String? = null,
)

/** `GET /sets/{setId}?page=&limit=`. */
@Serializable
data class PokeWalletSetDetailDto(
    val set: PokeWalletSetHeaderDto? = null,
    val cards: List<PokeWalletCardDto> = emptyList(),
    val pagination: PokeWalletPaginationDto? = null,
)

@Serializable
data class PokeWalletSetHeaderDto(
    val name: String? = null,
    @SerialName("set_code") val setCode: String? = null,
    @SerialName("set_id") val setId: String? = null,
    @SerialName("total_cards") val totalCards: Int? = null,
    val language: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
)

@Serializable
data class PokeWalletPaginationDto(
    val page: Int = 1,
    val limit: Int? = null,
    val total: Int? = null,
    @SerialName("total_pages") val totalPages: Int = 1,
)
