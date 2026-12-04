package br.com.pokescan.inventory.domain.inventory.carddata

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CancellationException

/**
 * Fluxo único de dados de carta:
 *
 * 1. **Cache local** (Room): devolve na hora se estiver dentro do [metadataTtlMs] e tiver os
 *    campos pedidos.
 * 2. **TCGdex** (timeout curto no cliente): grava no cache e devolve.
 * Chinês (`zh`): cache → PokéWallet → TCGdex. Cartas `pw-` (baixadas da PokéWallet) param no cache.
 * 3. **PokéWallet**: só quando a TCGdex falha (timeout, rede, 5xx, 429), não tem a carta ou não
 *    tem o campo pedido (ex.: raridade). Passa pelo [guard] (cota por hora/dia e circuito).
 * 4. Se nada respondeu, devolve o cache vencido marcado como `stale` (stale-if-error).
 */
class ResilientCardDataService(
    private val cache: CardDataCache,
    private val primary: PrimaryCardSource,
    private val backup: BackupCardSource,
    private val guard: BackupQuotaGuard,
    private val clock: ClockProvider,
    private val logger: AppLogger,
    private val metadataTtlMs: Long = DEFAULT_METADATA_TTL_MS,
) : CardDataRepository {

    override suspend fun getCard(request: CardDataRequest): CardDataResult? = try {
        resolve(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.log(
            LogLevel.ERRO, LogType.DADOS_CARTA, request.tcgdexId,
            "Erro inesperado ao buscar dados da carta: ${e.javaClass.simpleName}", detail = e.message,
            tcgdexId = request.tcgdexId,
        )
        null
    }

    private suspend fun resolve(request: CardDataRequest): CardDataResult? {
        val id = request.tcgdexId
        val lang = request.languageCode
        val cached = cache.read(id, lang)
        if (cached != null && !request.forceRefresh && isFresh(cached.data) && satisfies(cached.data, request)) {
            return CardDataResult(cached.data, CardDataSource.CACHE, cachedFrom = cached.origin)
        }
        // Carta baixada da PokéWallet: o catálogo local já é o dado dela. Perguntar de novo não traz
        // o que falta (ex.: raridade, que as chinesas não têm lá) e só gasta cota.
        if (cached != null && !request.forceRefresh && isFresh(cached.data) && CatalogSources.isPokeWallet(id)) {
            return CardDataResult(cached.data, CardDataSource.CACHE, cachedFrom = cached.origin)
        }

        // Chinês: PokéWallet antes da TCGdex (que só tem o chinês tradicional, com poucas coleções).
        val backupFirst = request.allowBackup && backup.isConfigured && lang.startsWith("zh")
        val earlyBackup = if (backupFirst) tryBackup(request, cached?.data, "chinês: PokéWallet antes da TCGdex") else null
        if (earlyBackup != null && (satisfies(earlyBackup, request) || CatalogSources.isPokeWallet(id))) {
            return CardDataResult(earlyBackup, CardDataSource.POKEWALLET)
        }

        // 2. TCGdex
        val primaryResult = primary.fetch(id, lang)
        var partial: CardData? = null
        val primaryProblem: String = when (val outcome = primaryResult.outcome) {
            is FetchOutcome.Found -> {
                val data = outcome.data.withKnownIdentity(cached?.data)
                cache.write(data, CardDataSource.TCGDEX)
                if (satisfies(data, request)) return CardDataResult(data, CardDataSource.TCGDEX)
                partial = data
                "TCGdex sem ${missingFields(data, request)}"
            }
            FetchOutcome.NotFound -> "TCGdex não encontrou a carta"
            is FetchOutcome.Failed -> "TCGdex falhou (${outcome.kind}): ${outcome.reason}"
        }

        // 3. PokéWallet
        val fromBackup = if (request.allowBackup && !backupFirst) tryBackup(request, cached?.data ?: partial, primaryProblem) else earlyBackup
        if (fromBackup != null) {
            if (partial != null) {
                // A TCGdex tem a carta mas faltou um campo: completa com o backup.
                val merged = partial.complementWith(fromBackup)
                // Origem PokéWallet: a raridade dela (em inglês) não deve ir para o catálogo da TCGdex.
                cache.write(merged, CardDataSource.POKEWALLET)
                return CardDataResult(merged, CardDataSource.TCGDEX, complementedBy = CardDataSource.POKEWALLET)
            }
            return CardDataResult(fromBackup, CardDataSource.POKEWALLET)
        }

        // 4. Melhor resposta possível: dado parcial da TCGdex ou cache (vencido ou incompleto).
        if (partial != null) return CardDataResult(partial, CardDataSource.TCGDEX)
        if (cached != null) {
            return CardDataResult(cached.data, CardDataSource.CACHE, cachedFrom = cached.origin, stale = !isFresh(cached.data))
        }
        return null
    }

    private suspend fun tryBackup(request: CardDataRequest, known: CardData?, primaryProblem: String): CardData? {
        val id = request.tcgdexId
        if (!backup.isConfigured) return null
        val key = cache.lookupKey(id, request.languageCode) ?: known?.toLookupKey()
        if (key == null) {
            logger.log(
                LogLevel.AVISO, LogType.DADOS_CARTA, id,
                "Sem sigla/número para procurar na PokéWallet", detail = primaryProblem, tcgdexId = id,
            )
            return null
        }
        val denial = guard.tryAcquire()
        if (denial != null) {
            logger.log(
                LogLevel.AVISO, LogType.DADOS_CARTA, key.name ?: id,
                "PokéWallet não consultada: $denial", detail = primaryProblem, tcgdexId = id,
            )
            return null
        }
        val result = backup.fetch(key, id, request.languageCode, known?.externalId)
        return when (val outcome = result.outcome) {
            is FetchOutcome.Found -> {
                guard.recordSuccess(result.remainingHour, result.remainingDay)
                val data = outcome.data.copy(tcgdexId = id, languageCode = request.languageCode)
                    .withKnownIdentity(known, keepKnownName = true)
                cache.write(data, CardDataSource.POKEWALLET)
                logger.log(
                    LogLevel.INFO, LogType.DADOS_CARTA, data.name,
                    "Dados vindos da PokéWallet (${key.normalized})", detail = primaryProblem, tcgdexId = id,
                )
                data
            }
            FetchOutcome.NotFound -> {
                guard.recordSuccess(result.remainingHour, result.remainingDay)
                logger.log(
                    LogLevel.AVISO, LogType.DADOS_CARTA, key.name ?: id,
                    "Carta não encontrada na PokéWallet (${key.normalized})", detail = primaryProblem, tcgdexId = id,
                )
                null
            }
            is FetchOutcome.Failed -> {
                val opened = guard.recordFailure(outcome.kind, result.remainingHour, result.remainingDay)
                logger.log(
                    if (opened) LogLevel.ERRO else LogLevel.AVISO, LogType.DADOS_CARTA, key.name ?: id,
                    if (opened) "PokéWallet pausada (circuito aberto): ${outcome.kind}" else "PokéWallet falhou: ${outcome.kind}",
                    detail = "${outcome.reason} | $primaryProblem", tcgdexId = id,
                )
                null
            }
        }
    }

    private fun isFresh(data: CardData): Boolean = clock.now() - data.fetchedAt <= metadataTtlMs

    private fun satisfies(data: CardData, request: CardDataRequest): Boolean =
        (!request.requireRarity || !data.rarity.isNullOrBlank()) &&
            (!request.requireImage || !data.imageUrl.isNullOrBlank())

    private fun missingFields(data: CardData, request: CardDataRequest): String = listOfNotNull(
        "raridade".takeIf { request.requireRarity && data.rarity.isNullOrBlank() },
        "imagem".takeIf { request.requireImage && data.imageUrl.isNullOrBlank() },
    ).joinToString(" e ")

    companion object {
        const val DEFAULT_METADATA_TTL_MS = 30L * 24 * 60 * 60 * 1000
    }
}

/** Mantém o que o catálogo local já sabe (sigla, total, coleção, nome no idioma) e completa com [other]. */
internal fun CardData.withKnownIdentity(known: CardData?, keepKnownName: Boolean = false): CardData {
    if (known == null) return this
    return copy(
        name = if (keepKnownName && known.name.isNotBlank()) known.name else name,
        setCode = known.setCode ?: setCode,
        printedTotal = known.printedTotal ?: printedTotal,
        setName = known.setName ?: setName,
        number = known.number ?: number,
        externalId = externalId ?: known.externalId,
    )
}

/** Completa campos vazios com os do backup (sem trocar o nome/coleção do idioma do app). */
internal fun CardData.complementWith(other: CardData): CardData = copy(
    rarity = rarity?.takeIf { it.isNotBlank() } ?: other.rarity,
    imageUrl = imageUrl?.takeIf { it.isNotBlank() } ?: other.imageUrl,
    hp = hp ?: other.hp,
    types = types.ifEmpty { other.types },
    attacks = attacks.ifEmpty { other.attacks },
    externalId = externalId ?: other.externalId,
)

internal fun CardData.toLookupKey(): CardLookupKey? {
    val n = number?.takeIf { it.isNotBlank() } ?: return null
    return CardLookupKey(setCode = setCode, number = n, printedTotal = printedTotal, name = name)
}
