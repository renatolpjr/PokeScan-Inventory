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

/** `GET /v2/{lang}/sets/{id}`: dados da coleção + lista resumida das cartas. */
@Serializable
data class SetDetalheDto(
    val id: String,
    val name: String,
    val logo: String? = null,
    val symbol: String? = null,
    val releaseDate: String? = null,
    val cardCount: CardCountDto? = null,
    val serie: SerieRefDto? = null,
    val abbreviation: AbbreviationDto? = null,
    val cards: List<CardBriefDto> = emptyList(),
)

@Serializable
data class SerieRefDto(
    val id: String,
    val name: String? = null,
)

/** Sigla impressa na carta (ex.: `SVI`). Nem toda coleção/idioma tem. */
@Serializable
data class AbbreviationDto(
    val official: String? = null,
)

/** Carta resumida, como vem nas listas da API (sem raridade, PS, set...). */
@Serializable
data class CardBriefDto(
    val id: String,
    val localId: String,
    val name: String,
    val image: String? = null,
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
    // A lista `/cards?set=` não traz `set`: opcional para não quebrar a desserialização.
    val set: CardSetRefDto? = null,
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
