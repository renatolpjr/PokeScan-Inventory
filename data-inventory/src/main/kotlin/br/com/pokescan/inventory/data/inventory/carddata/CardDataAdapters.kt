package br.com.pokescan.inventory.data.inventory.carddata

import br.com.pokescan.inventory.core.network.NetworkFactory
import br.com.pokescan.inventory.core.network.dto.CardDetalheDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardDto
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.carddata.CardData
import br.com.pokescan.inventory.domain.inventory.carddata.CardKeyNormalizer
import br.com.pokescan.inventory.domain.inventory.carddata.CardLookupKey

/** Converte o detalhe da TCGdex (`GET /v2/{lang}/cards/{id}`) para [CardData]. */
object TcgdexCardAdapter {

    fun toCardData(
        dto: CardDetalheDto,
        languageCode: String,
        fetchedAt: Long,
        setCode: String? = null,
        printedTotal: Int? = null,
    ): CardData = CardData(
        tcgdexId = dto.id,
        languageCode = languageCode,
        name = dto.name,
        setName = dto.set.name,
        setCode = setCode,
        number = dto.localId,
        printedTotal = printedTotal,
        rarity = dto.rarity?.takeIf { it.isNotBlank() },
        imageUrl = lowResImage(dto.image),
        hp = dto.hp,
        types = dto.types,
        fetchedAt = fetchedAt,
    )

    /** A TCGdex devolve a base da imagem; a baixa resolução é `<base>/low.webp`. */
    fun lowResImage(base: String?): String? {
        val url = base?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (CatalogSources.isPokeWalletImage(url)) return if ('?' in url) url else CatalogSources.lowResImage(url)
        return if (url.endsWith(".webp") || url.endsWith(".png") || url.endsWith(".jpg")) url else "$url/low.webp"
    }
}

/** Converte resultados da PokéWallet para [CardData] e escolhe o resultado certo para a chave. */
object PokeWalletCardAdapter {

    fun toCardData(dto: PokeWalletCardDto, tcgdexId: String, languageCode: String, fetchedAt: Long): CardData {
        val info = dto.cardInfo
        val rawNumber = info.cardNumber
        return CardData(
            tcgdexId = tcgdexId,
            languageCode = languageCode,
            name = cleanName(info.name, rawNumber) ?: info.cleanName.orEmpty(),
            setName = info.setName,
            setCode = info.setCode?.takeUnless { code -> code.all { it.isDigit() } },
            number = rawNumber?.substringBefore('/')?.trim()?.takeIf { it.isNotEmpty() },
            printedTotal = CardKeyNormalizer.printedTotal(rawNumber),
            rarity = info.rarity?.takeIf { it.isNotBlank() },
            imageUrl = imageUrl(dto.id),
            hp = info.hp?.toDoubleOrNull()?.toInt(),
            types = listOfNotNull(info.cardType?.takeIf { it.isNotBlank() }),
            attacks = info.attacks.orEmpty().map(::stripHtml),
            externalId = dto.id,
            fetchedAt = fetchedAt,
        )
    }

    /**
     * Melhor resultado para a chave: só cartas (não selados) cuja sigla+número batem
     * ([CardKeyNormalizer.matches]). Empate: prefere a que tem raridade.
     */
    fun pickBest(results: List<PokeWalletCardDto>, key: CardLookupKey): PokeWalletCardDto? =
        results
            .filter { it.cardInfo.productType == null || it.cardInfo.productType == "card" }
            .filter {
                CardKeyNormalizer.matches(
                    key = key,
                    setCode = it.cardInfo.setCode,
                    number = it.cardInfo.cardNumber,
                    printedTotal = CardKeyNormalizer.printedTotal(it.cardInfo.cardNumber),
                    name = cleanName(it.cardInfo.name, it.cardInfo.cardNumber) ?: it.cardInfo.cleanName,
                )
            }
            .sortedByDescending { !it.cardInfo.rarity.isNullOrBlank() }
            .firstOrNull()

    /** "Gourgeist ex - 041/086" → "Gourgeist ex". */
    fun cleanName(name: String?, number: String?): String? {
        val text = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (number != null && text.endsWith(" - $number")) return text.removeSuffix(" - $number").trim()
        return text
    }

    /** Imagem em baixa resolução; o download exige o cabeçalho `X-API-Key`. */
    fun imageUrl(id: String): String = "${NetworkFactory.POKEWALLET_BASE_URL}images/$id?size=low"

    private fun stripHtml(text: String): String =
        text.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ").replace(Regex("<[^>]+>"), "")
            .replace(Regex("\\s+"), " ").trim()
}
