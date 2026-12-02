package br.com.pokescan.inventory.data.catalog

import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.network.TcgdexApi

class CatalogSyncManager(
    private val api: TcgdexApi,
    private val catalogDao: CatalogDao,
) {
    suspend fun sync(language: String) {
        val syncedAt = System.currentTimeMillis()
        val sets = api.getSets(language).map {
            CatalogSetEntity(
                id = it.id,
                lang = language,
                name = it.name,
                printedTotal = it.cardCount?.official,
                total = it.cardCount?.total,
                symbolUrl = it.symbol,
                logoUrl = it.logo,
                syncedAt = syncedAt,
            )
        }
        catalogDao.upsertSets(sets)

        sets.forEach { set ->
            val cards = api.getCardsBySet(language, set.id).map { card ->
                CatalogCardEntity(
                    id = card.id,
                    lang = language,
                    localId = card.localId,
                    name = card.name,
                    setId = card.set.id,
                    setName = card.set.name,
                    imageBase = card.image,
                    rarity = card.rarity,
                    category = card.category,
                    illustrator = card.illustrator,
                    hp = card.hp,
                    types = card.types,
                    syncedAt = syncedAt,
                )
            }
            catalogDao.upsertCards(cards)
        }
    }
}
