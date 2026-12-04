package br.com.pokescan.inventory.data.inventory.pricing

import android.content.Context
import android.util.Log
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.entity.MarketPriceEntity
import br.com.pokescan.inventory.core.database.entity.MypSetFormatEntity
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceCalculator
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceStatus
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardsGateway
import br.com.pokescan.inventory.domain.inventory.pricing.MypPriceResolver
import br.com.pokescan.inventory.domain.inventory.pricing.PriceResolution
import br.com.pokescan.inventory.domain.inventory.pricing.PriceTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Busca e guarda os preços do MYP Cards. Cada carta é localizada pelo [MypPriceResolver]
 * (que aprende o formato do código por coleção) e o preço é resumido em mínimo/médio/máximo
 * pelo [MarketPriceCalculator].
 */
class DefaultMarketPriceRepository(
    private val context: Context,
    private val dao: MarketPriceDao,
    private val catalogDao: CatalogDao,
    private val gateway: MypCardsGateway,
    private val clock: ClockProvider,
) : MarketPriceRepository {

    private val store = RoomMypSetFormatStore(dao, clock)
    private val resolver = MypPriceResolver(gateway, store)
    private val seedMutex = Mutex()
    private var seeded = false

    override fun observePrices(): Flow<Map<String, MarketPrice>> =
        dao.observeAllPrices().map { list -> list.associate { MarketPrice.key(it.tcgdexId, it.languageCode) to it.toDomain() } }

    override fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPrice?> =
        dao.observePrice(tcgdexId, languageCode.lowercase()).map { it?.toDomain() }

    override suspend fun refresh(tcgdexId: String, languageCode: String): MarketPrice? = withContext(Dispatchers.IO) {
        if (tcgdexId.isBlank() || tcgdexId == UNIDENTIFIED_ID) return@withContext null
        ensureSeeded()
        val lang = languageCode.lowercase()
        val target = buildTarget(tcgdexId) ?: run {
            Log.w(TAG, "$tcgdexId: carta fora do catálogo local, sem como montar o código")
            return@withContext null
        }
        val resolution = resolver.resolve(target)
        val entity = when (resolution) {
            is PriceResolution.Found -> {
                val range = MarketPriceCalculator.rangeFor(resolution.product, lang)
                MarketPriceEntity(
                    tcgdexId = tcgdexId,
                    languageCode = lang,
                    status = if (range.isEmpty) MarketPriceStatus.NOT_FOUND.name else MarketPriceStatus.FOUND.name,
                    minPrice = range.min,
                    avgPrice = range.avg,
                    maxPrice = range.max,
                    mypProductId = resolution.product.internalCode,
                    mypCardCode = resolution.product.cardCode,
                    productUrl = resolution.product.link,
                    detail = if (range.isEmpty) "sem ofertas no idioma" else resolution.via,
                    fetchedAt = clock.now(),
                )
            }
            is PriceResolution.NotFound -> MarketPriceEntity(
                tcgdexId = tcgdexId,
                languageCode = lang,
                status = MarketPriceStatus.NOT_FOUND.name,
                detail = resolution.attempts.joinToString(" ; ").take(MAX_DETAIL),
                fetchedAt = clock.now(),
            )
            is PriceResolution.Failed -> {
                // Falha temporária: mantém o preço anterior, se houver.
                val previous = dao.getPrice(tcgdexId, lang)
                previous?.copy(detail = "falha: ${resolution.reason}")
                    ?: MarketPriceEntity(
                        tcgdexId = tcgdexId,
                        languageCode = lang,
                        status = MarketPriceStatus.ERROR.name,
                        detail = resolution.reason,
                        fetchedAt = clock.now(),
                    )
            }
        }
        Log.i(TAG, "$tcgdexId/$lang: ${entity.status} min=${entity.minPrice} med=${entity.avgPrice} max=${entity.maxPrice} codigo=${entity.mypCardCode} tentativas=${resolution.attempts}")
        dao.upsertPrice(entity)
        entity.toDomain()
    }

    /** Cartas que precisam de preço: sem preço, com erro ou mais velhas que [maxAgeMs]. */
    suspend fun needsUpdate(tcgdexId: String, languageCode: String, maxAgeMs: Long): Boolean {
        val current = dao.getPrice(tcgdexId, languageCode.lowercase()) ?: return true
        val age = clock.now() - current.fetchedAt
        return when (current.status) {
            MarketPriceStatus.ERROR.name -> true
            MarketPriceStatus.NOT_FOUND.name -> age > NOT_FOUND_RETRY_MS
            else -> age > maxAgeMs
        }
    }

    private suspend fun buildTarget(tcgdexId: String): PriceTarget? {
        val cards = catalogDao.findCardInAllLanguages(tcgdexId)
        val card = cards.firstOrNull()
        val setId = card?.setId ?: tcgdexId.substringBeforeLast('-', "").ifEmpty { return null }
        val localId = card?.localId ?: tcgdexId.substringAfterLast('-')
        val sets = catalogDao.findSetInAllLanguages(setId)
        // Nome em inglês primeiro (o MYP sempre tem name_en), depois português.
        val names = cards.sortedBy { LANGUAGE_ORDER.indexOf(it.lang).let { i -> if (i < 0) 99 else i } }
            .filter { it.lang in LANGUAGE_ORDER }
            .map { it.name }
        return PriceTarget(
            tcgdexId = tcgdexId,
            setId = setId,
            localId = localId,
            printedTotal = sets.firstNotNullOfOrNull { it.printedTotal },
            printedCode = sets.firstNotNullOfOrNull { it.printedCode },
            names = names,
            knownProductId = dao.getKnownProductId(tcgdexId),
        )
    }

    /** Carrega o mapa validado TCGdex → MYP (assets/mypcards_sets.json) sem apagar o aprendido. */
    private suspend fun ensureSeeded() = seedMutex.withLock {
        if (seeded) return@withLock
        runCatching {
            val json = context.assets.open(SEED_ASSET).bufferedReader().use { it.readText() }
            val array = JSONArray(json)
            val now = clock.now()
            val entities = (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                MypSetFormatEntity(
                    setId = o.getString("setId"),
                    editionCode = o.optString("editionCode").ifEmpty { null },
                    codePrefix = o.optString("prefix").ifEmpty { null },
                    numberWidth = if (o.has("numberWidth") && !o.isNull("numberWidth")) o.getInt("numberWidth") else null,
                    totalSuffix = if (o.has("totalSuffix") && !o.isNull("totalSuffix")) o.getString("totalSuffix") else null,
                    lowercaseLetters = o.optBoolean("lowercaseLetters", false),
                    source = "SEED",
                    updatedAt = now,
                )
            }
            dao.insertSetFormatsIfAbsent(entities)
        }.onFailure { Log.w(TAG, "Falha ao carregar $SEED_ASSET: ${it.javaClass.simpleName}") }
        seeded = true
    }

    private fun MarketPriceEntity.toDomain() = MarketPrice(
        tcgdexId = tcgdexId,
        languageCode = languageCode,
        status = runCatching { MarketPriceStatus.valueOf(status) }.getOrDefault(MarketPriceStatus.ERROR),
        min = minPrice,
        avg = avgPrice,
        max = maxPrice,
        productUrl = productUrl,
        fetchedAt = fetchedAt,
    )

    companion object {
        const val TAG = "PokeScanPrices"
        const val SEED_ASSET = "mypcards_sets.json"
        const val MAX_DETAIL = 500
        const val NOT_FOUND_RETRY_MS = 7L * 24 * 60 * 60 * 1000
        private val LANGUAGE_ORDER = listOf("en", "pt")
    }
}
