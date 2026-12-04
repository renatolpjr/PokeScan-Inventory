package br.com.pokescan.inventory.data.inventory.carddata

import br.com.pokescan.inventory.core.database.dao.CardDataDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.ApiQuotaStateEntity
import br.com.pokescan.inventory.core.database.entity.CardDataCacheEntity
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.domain.inventory.carddata.CachedCard
import br.com.pokescan.inventory.domain.inventory.carddata.CardData
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataCache
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataSource
import br.com.pokescan.inventory.domain.inventory.carddata.CardLookupKey
import br.com.pokescan.inventory.domain.inventory.carddata.QuotaState
import br.com.pokescan.inventory.domain.inventory.carddata.QuotaStateStore

/**
 * Cache local: a tabela `card_data_cache` (o que o fluxo resiliente já buscou) por cima do
 * catálogo sincronizado (`catalog_cards`/`catalog_sets`), que já é um cache da TCGdex.
 * A identidade impressa (sigla, total, coleção) vem sempre do catálogo quando ele tem.
 */
class RoomCardDataCache(
    private val dao: CardDataDao,
    private val catalogDao: CatalogDao,
) : CardDataCache {

    override suspend fun read(tcgdexId: String, languageCode: String): CachedCard? {
        val fromCatalog = catalogCard(tcgdexId, languageCode)
        val stored = dao.get(tcgdexId, languageCode)
        if (stored == null) return fromCatalog?.let { CachedCard(it, CardDataSource.TCGDEX) }
        val data = stored.toDomain().let { cached ->
            if (fromCatalog == null) {
                cached
            } else {
                cached.copy(
                    name = fromCatalog.name.ifBlank { cached.name },
                    setName = fromCatalog.setName ?: cached.setName,
                    setCode = fromCatalog.setCode ?: cached.setCode,
                    number = fromCatalog.number ?: cached.number,
                    printedTotal = fromCatalog.printedTotal ?: cached.printedTotal,
                    rarity = cached.rarity ?: fromCatalog.rarity,
                    imageUrl = cached.imageUrl ?: fromCatalog.imageUrl,
                )
            }
        }
        val origin = runCatching { CardDataSource.valueOf(stored.origin) }.getOrDefault(CardDataSource.TCGDEX)
        return CachedCard(data, origin)
    }

    override suspend fun write(data: CardData, origin: CardDataSource) {
        dao.upsert(data.toEntity(origin))
        // Raridade da TCGdex também vai para o catálogo (a sincronização por lista não traz).
        val rarity = data.rarity
        if (origin == CardDataSource.TCGDEX && !rarity.isNullOrBlank()) {
            catalogDao.updateRarity(data.tcgdexId, data.languageCode, rarity)
        }
    }

    override suspend fun lookupKey(tcgdexId: String, languageCode: String): CardLookupKey? {
        val cards = catalogDao.findCardInAllLanguages(tcgdexId)
        val card = cards.firstOrNull { it.lang == languageCode } ?: cards.firstOrNull() ?: return null
        val identity = identity(card)
        // A PokéWallet indexa em inglês: o nome em inglês ajuda quando não há sigla. Japonês/chinês
        // sem a carta em inglês no catálogo: o nome latino calculado (v6).
        val englishName = cards.firstOrNull { it.lang == "en" }?.name
            ?: card.latinName?.takeIf { it.isNotBlank() }
        return CardLookupKey(
            setCode = identity.first,
            number = card.localId,
            printedTotal = identity.second,
            name = englishName ?: card.name,
        )
    }

    private suspend fun catalogCard(tcgdexId: String, languageCode: String): CardData? {
        val card = catalogDao.findCardInAllLanguages(tcgdexId).firstOrNull { it.lang == languageCode } ?: return null
        val (setCode, printedTotal) = identity(card)
        val setName = card.setName ?: catalogDao.findSetInAllLanguages(card.setId).firstOrNull { it.lang == languageCode }?.name
        return CardData(
            tcgdexId = card.id,
            languageCode = card.lang,
            name = card.name,
            setName = setName,
            setCode = setCode,
            number = card.localId,
            printedTotal = printedTotal,
            rarity = card.rarity?.takeIf { it.isNotBlank() },
            imageUrl = TcgdexCardAdapter.lowResImage(card.imageBase),
            hp = card.hp,
            types = card.types,
            fetchedAt = card.syncedAt,
        )
    }

    /** Sigla impressa (catálogo ou mapa fixo) e total impresso da coleção. */
    private suspend fun identity(card: CatalogCardEntity): Pair<String?, Int?> {
        val sets = catalogDao.findSetInAllLanguages(card.setId)
        val code = sets.firstNotNullOfOrNull { it.printedCode?.takeIf { c -> c.isNotBlank() } }
            ?: catalogDao.findPrintedCodeFromMap(card.setId)
        val total = sets.firstOrNull { it.lang == card.lang }?.printedTotal ?: sets.firstNotNullOfOrNull { it.printedTotal }
        return code to total
    }

    private fun CardDataCacheEntity.toDomain() = CardData(
        tcgdexId = tcgdexId,
        languageCode = languageCode,
        name = name,
        setName = setName,
        setCode = setCode,
        number = number,
        printedTotal = printedTotal,
        rarity = rarity,
        imageUrl = imageUrl,
        hp = hp,
        types = types,
        attacks = attacks,
        externalId = externalId,
        fetchedAt = fetchedAt,
    )

    private fun CardData.toEntity(origin: CardDataSource) = CardDataCacheEntity(
        tcgdexId = tcgdexId,
        languageCode = languageCode,
        origin = origin.name,
        name = name,
        setName = setName,
        setCode = setCode,
        number = number,
        printedTotal = printedTotal,
        rarity = rarity,
        imageUrl = imageUrl,
        hp = hp,
        types = types,
        attacks = attacks,
        externalId = externalId,
        fetchedAt = fetchedAt,
    )
}

/** Estado do limitador/circuito da PokéWallet na tabela `api_quota_state`. */
class RoomQuotaStateStore(
    private val dao: CardDataDao,
    private val api: String = POKEWALLET,
) : QuotaStateStore {

    override suspend fun load(): QuotaState = dao.getQuota(api)?.let {
        QuotaState(
            hourWindowStart = it.hourWindowStart,
            hourCount = it.hourCount,
            dayWindowStart = it.dayWindowStart,
            dayCount = it.dayCount,
            consecutiveFailures = it.consecutiveFailures,
            openUntil = it.openUntil,
            reportedRemainingHour = it.reportedRemainingHour,
            reportedRemainingDay = it.reportedRemainingDay,
        )
    } ?: QuotaState()

    override suspend fun save(state: QuotaState) {
        dao.upsertQuota(
            ApiQuotaStateEntity(
                api = api,
                hourWindowStart = state.hourWindowStart,
                hourCount = state.hourCount,
                dayWindowStart = state.dayWindowStart,
                dayCount = state.dayCount,
                consecutiveFailures = state.consecutiveFailures,
                openUntil = state.openUntil,
                reportedRemainingHour = state.reportedRemainingHour,
                reportedRemainingDay = state.reportedRemainingDay,
            ),
        )
    }

    companion object {
        const val POKEWALLET = "pokewallet"
    }
}
