package br.com.pokescan.inventory.data.inventory.catalog

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogCardEntity
import br.com.pokescan.inventory.core.database.entity.CatalogSetEntity
import br.com.pokescan.inventory.core.network.PokeWalletApi
import br.com.pokescan.inventory.core.network.dto.PokeWalletCardDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetDto
import br.com.pokescan.inventory.core.network.dto.PokeWalletSetHeaderDto
import br.com.pokescan.inventory.data.inventory.carddata.PokeWalletCardAdapter
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.carddata.BackupQuotaGuard
import br.com.pokescan.inventory.domain.inventory.carddata.CardKeyNormalizer
import br.com.pokescan.inventory.domain.inventory.carddata.FailureKind
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import retrofit2.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale

/** Converte coleções e cartas da PokéWallet para as tabelas do catálogo local. */
object PokeWalletCatalogMapper {

    /** Coleção listada em `GET /sets` (ainda sem cartas: `syncedAt` = 0). */
    fun setEntity(dto: PokeWalletSetDto, language: String, syncedAt: Long = 0L) = CatalogSetEntity(
        id = CatalogSources.pokeWalletId(dto.setId),
        lang = language,
        name = dto.name.trim(),
        serieName = SERIE_NAME,
        printedTotal = null,
        total = dto.numberCount ?: dto.cardCount,
        releaseDate = isoDate(dto.releaseDate),
        printedCode = printedCode(dto.setCode),
        syncedAt = syncedAt,
    )

    /**
     * Coleção depois de baixar as cartas: completa o que já estava gravado com o cabeçalho de
     * `GET /sets/{id}` e com o total impresso deduzido dos números ("041/086" → 86).
     */
    fun mergeSet(
        existing: CatalogSetEntity?,
        header: PokeWalletSetHeaderDto?,
        externalSetId: String,
        language: String,
        cards: List<CatalogCardEntity>,
        printedTotal: Int?,
        syncedAt: Long,
    ) = CatalogSetEntity(
        id = CatalogSources.pokeWalletId(externalSetId),
        lang = language,
        name = header?.name?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.name ?: externalSetId,
        serieName = SERIE_NAME,
        printedTotal = printedTotal ?: existing?.printedTotal,
        total = existing?.total ?: cards.map { it.localId }.distinct().size,
        releaseDate = existing?.releaseDate ?: isoDate(header?.releaseDate),
        printedCode = printedCode(header?.setCode) ?: existing?.printedCode,
        syncedAt = syncedAt,
    )

    /**
     * Cartas de uma página: só `product_type = card` com número. A PokéWallet traz uma entrada por
     * impressão (normal, holo...), cada uma com id próprio; todas viram cartas do catálogo.
     */
    fun cardEntities(
        cards: List<PokeWalletCardDto>,
        externalSetId: String,
        setName: String?,
        language: String,
        syncedAt: Long,
    ): List<CatalogCardEntity> = cards
        .filter { it.cardInfo.productType == null || it.cardInfo.productType == "card" }
        .mapNotNull { dto ->
            val info = dto.cardInfo
            val number = localNumber(info.cardNumber) ?: return@mapNotNull null
            CatalogCardEntity(
                id = CatalogSources.pokeWalletId(dto.id),
                lang = language,
                localId = number,
                name = cleanCardName(PokeWalletCardAdapter.cleanName(info.name, info.cardNumber) ?: info.cleanName) ?: number,
                setId = CatalogSources.pokeWalletId(externalSetId),
                setName = setName,
                imageBase = CatalogSources.pokeWalletImageBase(dto.id),
                rarity = info.rarity?.takeIf { it.isNotBlank() },
                hp = info.hp?.toDoubleOrNull()?.toInt(),
                types = listOfNotNull(info.cardType?.takeIf { it.isNotBlank() }),
                syncedAt = syncedAt,
            )
        }
        .distinctBy { it.id }

    /**
     * Número da carta como impresso, sem o total: "041/086" → "041"; algumas coleções chinesas vêm
     * como decimal ("36.0" → "36", conferido em 30th Celebration - Simplified Chinese).
     */
    fun localNumber(cardNumber: String?): String? {
        val raw = cardNumber?.substringBefore('/')?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return DECIMAL_NUMBER.matchEntire(raw)?.groupValues?.get(1) ?: raw
    }

    /** "Pikachu (30thC 036)" / "Eevee ex (CSV9.5C 246)" → nome sem a sigla e o número entre parênteses. */
    fun cleanCardName(name: String?): String? =
        name?.replace(CODE_NUMBER_SUFFIX, "")?.trim()?.takeIf { it.isNotEmpty() }

    /** Total impresso mais comum entre os números "NNN/TTT" (null se as cartas não trazem total). */
    fun printedTotal(cards: List<PokeWalletCardDto>): Int? =
        cards.mapNotNull { CardKeyNormalizer.printedTotal(it.cardInfo.cardNumber) }
            .groupingBy { it }.eachCount()
            .maxByOrNull { it.value }?.key

    /** Sigla impressa em maiúsculas; ids numéricos ("24655") não são sigla. */
    fun printedCode(setCode: String?): String? =
        setCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && !it.all { c -> c.isDigit() || c == '-' } }

    /** "27th October, 2023" / "6 February 2026" → "2023-10-27" (ordena junto com as datas da TCGdex). */
    fun isoDate(text: String?): String? {
        val match = DATE.find(text?.trim().orEmpty()) ?: return null
        val (day, monthName, year) = match.destructured
        val month = MONTHS.indexOfFirst { monthName.lowercase(Locale.ROOT).startsWith(it) }
        if (month < 0) return null
        return String.format(Locale.ROOT, "%s-%02d-%02d", year, month + 1, day.toInt())
    }

    const val SERIE_NAME = "PokéWallet"
    private val DECIMAL_NUMBER = Regex("""(\d+)\.0+""")
    private val CODE_NUMBER_SUFFIX = Regex("""\s*\([A-Za-z0-9.\-]+\s+[A-Za-z]{0,3}\d+[A-Za-z]?\)$""")
    private val DATE = Regex("""(\d{1,2})(?:st|nd|rd|th)?\s+([A-Za-z]+),?\s+(\d{4})""")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
}

/** A cota da PokéWallet (ou o circuito) bloqueou; dá para retomar em [resumeAt] (epoch ms). */
class PokeWalletQuotaException(val reason: String, val resumeAt: Long) : Exception(reason)

/** Resultado de uma sincronização pela PokéWallet. */
sealed interface PokeWalletSyncResult {
    /** Terminou; `failures` coleções falharam. */
    data class Done(val sets: Int, val cards: Int, val failures: Int) : PokeWalletSyncResult

    /** Parou por cota/circuito; retomar a partir de `resumeAt` (epoch ms). */
    data class Paused(val reason: String, val resumeAt: Long, val setsDone: Int, val setsTotal: Int) : PokeWalletSyncResult

    /** Sem chave da PokéWallet. */
    data object NotConfigured : PokeWalletSyncResult
}

/**
 * Baixa o catálogo de um idioma pela PokéWallet:
 * 1. `GET /sets` (1 chamada, todas as coleções) e filtra pelo idioma ([CatalogSources.pokeWalletLanguages]);
 * 2. `GET /sets/{id}?limit=200` por coleção (1 chamada para quase todas; as maiores, 2–3).
 *
 * Toda chamada passa pelo [BackupQuotaGuard] (a mesma cota do fallback de dados da carta). Quando a
 * cota acaba devolve [PokeWalletSyncResult.Paused]; a próxima execução continua de onde parou, porque
 * as coleções já baixadas há menos de [FRESH_MS] são puladas.
 */
class PokeWalletCatalogSync(
    private val api: PokeWalletApi,
    private val catalogDao: CatalogDao,
    private val guard: BackupQuotaGuard,
    private val isConfigured: () -> Boolean,
    private val clock: ClockProvider,
    private val logger: AppLogger,
) {
    suspend fun sync(
        language: String,
        progress: suspend (done: Int, total: Int, current: String?) -> Unit = { _, _, _ -> },
    ): PokeWalletSyncResult {
        if (!isConfigured()) return PokeWalletSyncResult.NotConfigured
        val wanted = CatalogSources.pokeWalletLanguages(language)
        require(wanted.isNotEmpty()) { "A PokéWallet não tem coleções para o catálogo $language" }

        val all = try {
            call { api.getSets() }.data
        } catch (e: PokeWalletQuotaException) {
            return PokeWalletSyncResult.Paused(e.reason, e.resumeAt, 0, 0)
        }
        val sets = all.filter { it.language in wanted }
        catalogDao.insertSetsIfAbsent(sets.map { PokeWalletCatalogMapper.setEntity(it, language) })

        val now = clock.now()
        val stored = catalogDao.observeSetsWithCardCount(language).first().associateBy { it.set.id }
        val pending = sets.filter { dto ->
            val row = stored[CatalogSources.pokeWalletId(dto.setId)]
            row == null || row.syncedCards == 0 || now - row.set.syncedAt > FRESH_MS
        }
        val upToDate = sets.size - pending.size

        var failures = 0
        var cards = 0
        pending.forEachIndexed { index, dto ->
            progress(upToDate + index, sets.size, dto.name)
            try {
                cards += syncSet(language, dto.setId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PokeWalletQuotaException) {
                return PokeWalletSyncResult.Paused(e.reason, e.resumeAt, upToDate + index, sets.size)
            } catch (e: Exception) {
                failures += 1
                logger.log(LogLevel.AVISO, LogType.CATALOGO, dto.name, "PokéWallet: falha ao baixar a coleção", e.message)
                if (failures >= MAX_FAILURES) throw e
            }
        }
        progress(sets.size, sets.size, null)
        return PokeWalletSyncResult.Done(sets = pending.size, cards = cards, failures = failures)
    }

    /** Baixa (ou atualiza) uma coleção. `setId` pode vir com ou sem o prefixo `pw-`. Devolve o nº de cartas. */
    suspend fun syncSet(language: String, setId: String): Int {
        val externalId = CatalogSources.externalId(setId) ?: setId
        val appSetId = CatalogSources.pokeWalletId(externalId)
        val existing = catalogDao.findSetInAllLanguages(appSetId).firstOrNull { it.lang == language }
        val syncedAt = clock.now()

        val dtos = mutableListOf<PokeWalletCardDto>()
        var header: PokeWalletSetHeaderDto? = null
        var page = 1
        do {
            val body = call { api.getSet(externalId, page = page) }
            header = header ?: body.set
            dtos += body.cards
            val totalPages = body.pagination?.totalPages ?: 1
            page += 1
        } while (page <= totalPages && page <= MAX_PAGES)

        val setName = header?.name ?: existing?.name
        val cards = PokeWalletCatalogMapper.cardEntities(dtos, externalId, setName, language, syncedAt)
        val set = PokeWalletCatalogMapper.mergeSet(
            existing = existing,
            header = header,
            externalSetId = externalId,
            language = language,
            cards = cards,
            printedTotal = PokeWalletCatalogMapper.printedTotal(dtos),
            syncedAt = syncedAt,
        )
        catalogDao.upsertSets(listOf(set))
        catalogDao.upsertCards(cards)
        return cards.size
    }

    /** Uma chamada com cota: reserva no guard, registra o resultado e traduz 429/cota em [PokeWalletQuotaException]. */
    private suspend fun <T> call(block: suspend () -> Response<T>): T {
        guard.tryAcquire()?.let { throw PokeWalletQuotaException(it, guard.nextAvailableAt()) }
        val response = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedIOException) {
            guard.recordFailure(FailureKind.TIMEOUT)
            throw e
        } catch (e: IOException) {
            guard.recordFailure(FailureKind.NETWORK)
            throw e
        }
        val hour = response.headers()["X-RateLimit-Remaining-Hour"]?.toIntOrNull()
        val day = response.headers()["X-RateLimit-Remaining-Day"]?.toIntOrNull()
        val body = response.body()
        when {
            response.isSuccessful && body != null -> {
                guard.recordSuccess(hour, day)
                return body
            }
            response.code() == 429 -> {
                guard.recordFailure(FailureKind.RATE_LIMITED, hour, day)
                throw PokeWalletQuotaException("PokéWallet respondeu 429 (limite atingido)", guard.nextAvailableAt())
            }
            response.code() == 401 || response.code() == 403 -> {
                guard.recordFailure(FailureKind.UNAUTHORIZED, hour, day)
                throw IOException("PokéWallet recusou a chave (HTTP ${response.code()})")
            }
            response.code() >= 500 -> {
                guard.recordFailure(FailureKind.SERVER, hour, day)
                throw IOException("PokéWallet HTTP ${response.code()}")
            }
            else -> {
                guard.recordSuccess(hour, day)
                throw IOException("PokéWallet HTTP ${response.code()}")
            }
        }
    }

    companion object {
        /** Coleções baixadas há menos de 7 dias não são baixadas de novo na sincronização do idioma. */
        const val FRESH_MS = 7L * 24 * 60 * 60 * 1000
        private const val MAX_PAGES = 10
        private const val MAX_FAILURES = 5
    }
}
