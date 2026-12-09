package br.com.pokescan.inventory.data.inventory.pricing

import android.content.Context
import android.util.Log
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.entity.MarketPriceEntity
import br.com.pokescan.inventory.core.database.entity.MypSetFormatEntity
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameSource
import br.com.pokescan.inventory.domain.inventory.UNIDENTIFIED_ID
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPrice
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceCalculator
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceStatus
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardsGateway
import br.com.pokescan.inventory.domain.inventory.pricing.MypPriceResolver
import br.com.pokescan.inventory.domain.inventory.pricing.PriceResolution
import br.com.pokescan.inventory.domain.inventory.pricing.PriceTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.model.MarketPriceField
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRequest
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataSource
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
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
    private val itemDao: ScannedCardItemDao,
    private val gateway: MypCardsGateway,
    private val cardDataRepository: CardDataRepository,
    private val settingsDataStore: SettingsDataStore,
    private val logger: AppLogger,
    private val clock: ClockProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Nome em inglês das cartas japonesas/chinesas para a busca por nome (null nos testes). */
    private val latinNames: LatinNameResolver? = null,
) : MarketPriceRepository {

    private val store = RoomMypSetFormatStore(dao, clock)
    private val resolver = MypPriceResolver(gateway, store)
    private val seedMutex = Mutex()
    private var seeded = false

    override fun observePrices(): Flow<Map<String, MarketPrice>> =
        dao.observeAllPrices().map { list -> list.associate { MarketPrice.key(it.tcgdexId, it.languageCode) to it.toDomain() } }

    override fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPrice?> =
        dao.observePrice(tcgdexId, languageCode.lowercase()).map { it?.toDomain() }

    override suspend fun refresh(tcgdexId: String, languageCode: String): MarketPrice? = withContext(ioDispatcher) {
        if (tcgdexId.isBlank() || tcgdexId == UNIDENTIFIED_ID) return@withContext null
        ensureSeeded()
        val lang = languageCode.lowercase()
        val target = buildTarget(tcgdexId) ?: run {
            Log.w(TAG, "$tcgdexId: carta fora do catálogo local, sem como montar o código")
            logger.log(
                LogLevel.AVISO, LogType.PRECO, tcgdexId,
                "Carta fora do catálogo local: sincronize a coleção na aba Catálogo",
                tcgdexId = tcgdexId,
            )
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
        val price = entity.toDomain()
        val applied = if (price.status == MarketPriceStatus.FOUND) {
            price.valueFor(salePriceField())?.let { value ->
                itemDao.applyMarketPrice(tcgdexId, lang, value, clock.now())
                value
            }
        } else {
            null
        }
        logResult(target, lang, entity, resolution, applied)
        price
    }

    override suspend fun refreshForItem(itemId: String): Double? = withContext(ioDispatcher) {
        val item = itemDao.getById(itemId) ?: return@withContext null
        if (item.rarity.isNullOrBlank()) runCatching { ensureRarity(item.tcgdexId, item.languageCode) }
        val price = refresh(item.tcgdexId, item.languageCode) ?: return@withContext null
        if (price.status != MarketPriceStatus.FOUND) return@withContext null
        val value = price.valueFor(salePriceField()) ?: return@withContext null
        itemDao.forceMarketPrice(itemId, value, clock.now())
        value
    }

    override suspend fun refreshAfterCorrection(tcgdexId: String, languageCode: String): MarketPrice? =
        withContext(ioDispatcher) {
            if (tcgdexId.isBlank() || tcgdexId == UNIDENTIFIED_ID) return@withContext null
            // O produto já conhecido (id interno) foi achado com a numeração antiga: sem apagar,
            // o resolver o reutilizaria e o link continuaria apontando para a carta errada.
            dao.deletePrices(tcgdexId)
            refresh(tcgdexId, languageCode)
        }

    /** Campo do MYP usado como preço de venda (Configurações → Preços). */
    private suspend fun salePriceField(): MarketPriceField = settingsDataStore.exportSettings.first().csvMarketPrice

    /**
     * Raridade: as listas da TCGdex não trazem, então busca o detalhe da carta (1 chamada) e
     * grava no catálogo e nos itens sem raridade. Devolve true se a carta já tem raridade.
     */
    suspend fun ensureRarity(tcgdexId: String, languageCode: String): Boolean = withContext(ioDispatcher) {
        if (tcgdexId.isBlank() || tcgdexId == UNIDENTIFIED_ID) return@withContext true
        val catalogLang = catalogLanguage(languageCode)
        val cards = catalogDao.findCardInAllLanguages(tcgdexId)
        val known = cards.firstOrNull { it.lang == catalogLang && !it.rarity.isNullOrBlank() }?.rarity
        var source: CardDataSource? = null
        // Idioma do item primeiro (só cache + TCGdex); o inglês pode cair na PokéWallet.
        // A TCGdex grava a raridade no catálogo pelo cache do fluxo resiliente.
        val rarity = known ?: listOf(catalogLang, "en").distinct().firstNotNullOfOrNull { lang ->
            fetchRarity(lang, tcgdexId, allowBackup = lang == "en")?.let { (value, from) ->
                source = from
                value
            }
        }
        if (rarity == null) {
            logger.log(
                LogLevel.AVISO, LogType.DADOS_CARTA, cards.firstOrNull()?.name ?: tcgdexId,
                "Raridade não encontrada (cache, TCGdex e PokéWallet)", tcgdexId = tcgdexId,
            )
            return@withContext false
        }
        val updated = itemDao.fillRarity(tcgdexId, rarity)
        if (updated > 0) {
            logger.log(
                LogLevel.INFO, LogType.DADOS_CARTA, cards.firstOrNull()?.name ?: tcgdexId,
                "Raridade preenchida: $rarity ($updated item(ns))" + (source?.let { " · fonte: ${it.label}" } ?: ""), tcgdexId = tcgdexId,
            )
        }
        true
    }

    /** Raridade pelo fluxo resiliente (cache → TCGdex → PokéWallet) e a fonte que respondeu. */
    private suspend fun fetchRarity(lang: String, tcgdexId: String, allowBackup: Boolean): Pair<String, CardDataSource>? {
        val result = cardDataRepository.getCard(
            CardDataRequest(tcgdexId = tcgdexId, languageCode = lang, requireRarity = true, allowBackup = allowBackup),
        ) ?: return null
        val rarity = result.data.rarity?.takeIf { it.isNotBlank() } ?: return null
        val from = result.complementedBy ?: result.cachedFrom ?: result.source
        if (from == CardDataSource.POKEWALLET) Log.i(TAG, "raridade $lang/$tcgdexId via PokéWallet: $rarity")
        return rarity to from
    }

    /** O item ainda não tem raridade? */
    suspend fun needsRarity(tcgdexId: String): Boolean =
        itemDao.countWithoutRarity(tcgdexId) > 0

    private suspend fun logResult(
        target: PriceTarget,
        lang: String,
        entity: MarketPriceEntity,
        resolution: PriceResolution,
        applied: Double?,
    ) {
        val title = target.names.firstOrNull()?.let { "$it (${target.tcgdexId}, ${lang.uppercase()})" }
            ?: "${target.tcgdexId} (${lang.uppercase()})"
        val tentativas = buildString {
            append("Carta: ${target.tcgdexId} · coleção ${target.setId} · sigla ${target.printedCode ?: "-"} · ")
            append("número ${target.localId}/${target.printedTotal ?: "?"} · idioma ${lang.uppercase()}\n")
            if (target.names.isNotEmpty()) append("Nomes para busca: ${target.names.joinToString(", ")}\n")
            append("Tentativas (na ordem):\n")
            resolution.attempts.forEachIndexed { i, a -> append("  ${i + 1}. $a\n") }
            append("Cada chamada aparece como registro \"MYP Cards\" com requisição, resposta e tempo.")
        }
        when (entity.status) {
            MarketPriceStatus.FOUND.name -> logger.log(
                LogLevel.INFO, LogType.PRECO, title,
                "Preço encontrado: mín ${brl(entity.minPrice)} · méd ${brl(entity.avgPrice)} · máx ${brl(entity.maxPrice)}" +
                    (applied?.let { " · preço de venda ${brl(it)}" } ?: ""),
                detail = "Código MYP: ${entity.mypCardCode} · via ${entity.detail}\n$tentativas",
                tcgdexId = target.tcgdexId,
            )
            MarketPriceStatus.NOT_FOUND.name -> logger.log(
                LogLevel.AVISO, LogType.PRECO, title,
                if (entity.mypCardCode != null) "Carta encontrada no MYP, mas sem ofertas neste idioma"
                else "Carta não encontrada no MYP Cards",
                detail = tentativas,
                tcgdexId = target.tcgdexId,
            )
            else -> logger.log(
                LogLevel.ERRO, LogType.PRECO, title,
                "Falha ao consultar o MYP Cards: ${(resolution as? PriceResolution.Failed)?.reason ?: entity.detail}",
                detail = tentativas,
                tcgdexId = target.tcgdexId,
            )
        }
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
        val pokeWallet = CatalogSources.isPokeWallet(tcgdexId)
        // Nome em inglês primeiro (o MYP sempre tem name_en), depois português. Cartas da PokéWallet
        // (chinês) vêm com o nome em inglês: vale também, sem o "(CSV9.5C 246)" do fim.
        val names = cards.sortedBy { LANGUAGE_ORDER.indexOf(it.lang).let { i -> if (i < 0) 99 else i } }
            .filter { it.lang in LANGUAGE_ORDER || pokeWallet }
            .map { if (pokeWallet) CatalogSources.cleanPokeWalletName(it.name) else it.name }
            // Japonês/chinês: o nome em inglês calculado (Pokémon, itens, energias). O nome do TCG
            // indonésio e a romanização não existem no MYP e só gastariam a cota da busca.
            .plus(cards.mapNotNull { card -> latinNames?.resolve(card.name)?.takeIf { it.source in MYP_SEARCHABLE }?.value })
            .distinct()
        // Total impresso: o da coleção (TCGdex, ou aprendido pelo rodapé nas da PokéWallet); senão
        // o de um item desta carta com a numeração completa ("246/208"). Na PokéWallet o item
        // (corrigido à mão por último) vale mais que o total aprendido de uma leitura do rodapé,
        // que pode ter errado um dígito (071 lido 070).
        val itemTotal = itemDao.findFullCardNumber(tcgdexId)?.substringAfter('/')?.trim()?.trimStart('0')?.toIntOrNull()
        val setTotal = sets.firstNotNullOfOrNull { it.printedTotal }
        val printedTotal = if (pokeWallet) itemTotal ?: setTotal else setTotal ?: itemTotal
        // Coleção só asiática (japonês "SV6", "M2a", "S12a"): a TCGdex não traz a sigla impressa, mas o
        // id da coleção é a própria sigla e o MYP usa ela em minúsculas (pokemon_sv6_108/101).
        val asianOnly = !pokeWallet && sets.isNotEmpty() && sets.none { it.lang in LANGUAGE_ORDER }
        val printedCode = sets.firstNotNullOfOrNull { it.printedCode?.takeIf(String::isNotBlank) }
            ?: setId.takeIf { asianOnly && ASIAN_SET_ID.matches(it) }
        return PriceTarget(
            tcgdexId = tcgdexId,
            setId = setId,
            localId = localId,
            printedTotal = printedTotal,
            printedCode = printedCode,
            names = names,
            knownProductId = dao.getKnownProductId(tcgdexId),
            codeFirst = asianOnly && printedCode != null,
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

        /** Idioma do item (`pt`, `en`, `ja`, `zh`) → catálogo da TCGdex. */
        fun catalogLanguage(languageCode: String): String = when (val code = languageCode.lowercase()) {
            "zh" -> "zh-tw"
            else -> code
        }

        private fun brl(value: Double?): String =
            value?.let { java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR")).format(it) } ?: "—"
        const val SEED_ASSET = "mypcards_sets.json"
        const val MAX_DETAIL = 500
        const val NOT_FOUND_RETRY_MS = 7L * 24 * 60 * 60 * 1000
        private val LANGUAGE_ORDER = listOf("en", "pt")

        /** Id de coleção japonesa que é a sigla impressa: SV6, SV9a, S12a, M2a, SM12a, SVK. */
        private val ASIAN_SET_ID = Regex("^[A-Za-z]{1,3}\\d{0,2}[A-Za-z]?$")
        private val MYP_SEARCHABLE = setOf(LatinNameSource.DICIONARIO, LatinNameSource.POKEMON, LatinNameSource.ENERGIA)
    }
}
