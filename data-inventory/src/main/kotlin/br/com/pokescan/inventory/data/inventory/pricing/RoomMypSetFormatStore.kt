package br.com.pokescan.inventory.data.inventory.pricing

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.entity.MypSetFormatEntity
import br.com.pokescan.inventory.domain.inventory.pricing.MypCodeFormat
import br.com.pokescan.inventory.domain.inventory.pricing.MypSetFormatStore
import br.com.pokescan.inventory.domain.inventory.pricing.MypSetKnowledge

class RoomMypSetFormatStore(
    private val dao: MarketPriceDao,
    private val clock: ClockProvider,
) : MypSetFormatStore {

    override suspend fun get(setId: String): MypSetKnowledge? = dao.getSetFormat(setId)?.let { e ->
        MypSetKnowledge(
            setId = e.setId,
            editionCode = e.editionCode,
            format = e.codePrefix?.let { MypCodeFormat(it, e.numberWidth, e.totalSuffix, e.lowercaseLetters) },
            successes = e.successes,
            failures = e.failures,
        )
    }

    override suspend fun recordSuccess(setId: String, editionCode: String?, format: MypCodeFormat) {
        val old = dao.getSetFormat(setId)
        dao.upsertSetFormat(
            MypSetFormatEntity(
                setId = setId,
                editionCode = editionCode ?: old?.editionCode,
                codePrefix = format.prefix,
                numberWidth = format.numberWidth,
                totalSuffix = format.totalSuffix,
                lowercaseLetters = format.lowercaseLetters,
                successes = (old?.successes ?: 0) + 1,
                failures = old?.failures ?: 0,
                source = "LEARNED",
                updatedAt = clock.now(),
            ),
        )
    }

    override suspend fun recordFailure(setId: String) {
        val old = dao.getSetFormat(setId)
        dao.upsertSetFormat(
            (old ?: MypSetFormatEntity(setId = setId, updatedAt = clock.now()))
                .copy(failures = (old?.failures ?: 0) + 1, updatedAt = clock.now()),
        )
    }
}
