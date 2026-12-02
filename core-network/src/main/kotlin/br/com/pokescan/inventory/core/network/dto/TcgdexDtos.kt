package br.com.pokescan.inventory.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SetResumoDto(
    val id: String,
    val name: String,
    val logo: String? = null,
    val symbol: String? = null,
    @SerialName("cardCount") val cardCount: CardCountDto? = null,
)

@Serializable
data class CardCountDto(
    val total: Int? = null,
    val official: Int? = null,
)

@Serializable
data class SetDetalheDto(
    val id: String,
    val name: String,
    val logo: String? = null,
    val symbol: String? = null,
    val cards: CardCountDto? = null,
)

@Serializable
data class CardResumoDto(
    val id: String,
    val localId: String,
    val name: String,
    val image: String? = null,
    val rarity: String? = null,
    val category: String? = null,
    val illustrator: String? = null,
    val hp: Int? = null,
    val types: List<String> = emptyList(),
    val set: CardSetRefDto,
)

@Serializable
data class CardSetRefDto(
    val id: String,
    val name: String? = null,
)

@Serializable
data class CardDetalheDto(
    val id: String,
    val localId: String,
    val name: String,
    val image: String? = null,
    val rarity: String? = null,
    val category: String? = null,
    val illustrator: String? = null,
    val hp: Int? = null,
    val types: List<String> = emptyList(),
    val set: CardSetRefDto,
)
