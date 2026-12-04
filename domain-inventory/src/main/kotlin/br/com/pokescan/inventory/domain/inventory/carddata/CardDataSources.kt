package br.com.pokescan.inventory.domain.inventory.carddata

/** Por que uma API falhou (decide se vale tentar o backup e se abre o circuito). */
enum class FailureKind { TIMEOUT, NETWORK, SERVER, RATE_LIMITED, UNAUTHORIZED, NOT_CONFIGURED, OTHER }

sealed interface FetchOutcome {
    data class Found(val data: CardData) : FetchOutcome
    data object NotFound : FetchOutcome
    data class Failed(val kind: FailureKind, val reason: String) : FetchOutcome
}

/** Resposta de uma API, com a cota restante quando ela informa (cabeçalhos X-RateLimit-*). */
data class RemoteResult(
    val outcome: FetchOutcome,
    val remainingHour: Int? = null,
    val remainingDay: Int? = null,
)

/** API primária (TCGdex), consultada pelo id do app. */
interface PrimaryCardSource {
    suspend fun fetch(tcgdexId: String, languageCode: String): RemoteResult
}

/** API de backup (PokéWallet), consultada pela chave sigla + número (ou pelo id já conhecido). */
interface BackupCardSource {
    val isConfigured: Boolean
    suspend fun fetch(key: CardLookupKey, tcgdexId: String, languageCode: String, knownExternalId: String?): RemoteResult
}

data class CachedCard(
    val data: CardData,
    /** Fonte que gerou o dado guardado. */
    val origin: CardDataSource,
)

/** Cache local (Room). */
interface CardDataCache {
    suspend fun read(tcgdexId: String, languageCode: String): CachedCard?
    suspend fun write(data: CardData, origin: CardDataSource)

    /** Sigla + número + total + nome pelo catálogo local, para procurar a carta no backup. */
    suspend fun lookupKey(tcgdexId: String, languageCode: String): CardLookupKey?
}
