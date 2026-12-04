package br.com.pokescan.inventory.domain.inventory.carddata

/**
 * Dados de uma carta no formato único do app, venham do cache local, da TCGdex ou da
 * PokéWallet. Os adaptadores de cada API convertem a resposta para cá.
 */
data class CardData(
    /** Id da TCGdex (chave do app, ex.: `me04-041`). */
    val tcgdexId: String,
    /** Idioma do catálogo (`pt`, `en`, `ja`, `zh-tw`). */
    val languageCode: String,
    val name: String,
    val setName: String? = null,
    /** Sigla impressa da coleção (ex.: `CRI`). */
    val setCode: String? = null,
    /** Número como impresso, sem o total (ex.: `041`, `TG05`). */
    val number: String? = null,
    val printedTotal: Int? = null,
    val rarity: String? = null,
    /** URL de uma imagem baixável em baixa resolução (pode exigir a chave, se for da PokéWallet). */
    val imageUrl: String? = null,
    val hp: Int? = null,
    val types: List<String> = emptyList(),
    val attacks: List<String> = emptyList(),
    /** Id da carta na fonte de backup (PokéWallet), para não buscar de novo. */
    val externalId: String? = null,
    val fetchedAt: Long = 0L,
)

/** Fonte que respondeu a consulta. */
enum class CardDataSource(val label: String) {
    CACHE("Cache local"),
    TCGDEX("TCGdex"),
    POKEWALLET("PokéWallet"),
}

data class CardDataResult(
    val data: CardData,
    /** Quem respondeu esta consulta. */
    val source: CardDataSource,
    /** Para respostas do cache: de onde o dado veio originalmente. */
    val cachedFrom: CardDataSource? = null,
    /** Dado vencido devolvido porque nenhuma fonte respondeu (stale-if-error). */
    val stale: Boolean = false,
    /** Fonte que completou campos que faltavam (ex.: raridade vinda da PokéWallet). */
    val complementedBy: CardDataSource? = null,
)

data class CardDataRequest(
    val tcgdexId: String,
    /** Idioma do catálogo (`pt`, `en`, `ja`, `zh-tw`). */
    val languageCode: String,
    /** Só aceita do cache/fonte se tiver raridade. */
    val requireRarity: Boolean = false,
    /** Só aceita do cache/fonte se tiver imagem. */
    val requireImage: Boolean = false,
    /** Permite usar a PokéWallet (limite de 100 consultas/hora no plano gratuito). */
    val allowBackup: Boolean = true,
    /** Ignora o cache válido e consulta as APIs. */
    val forceRefresh: Boolean = false,
)

/**
 * Ponto único para dados de carta: cache local → TCGdex → PokéWallet. Quem chama não sabe (nem
 * precisa saber) qual fonte respondeu; a origem vem em [CardDataResult.source].
 */
interface CardDataRepository {
    /** `null` quando nenhuma fonte tem a carta e não há nada no cache. Nunca lança (exceto cancelamento). */
    suspend fun getCard(request: CardDataRequest): CardDataResult?
}

/** Estado do fallback mostrado em Ajustes. */
data class BackupStatus(
    val configured: Boolean,
    /** De onde vem a chave: "Ajustes", "local.properties" ou null. */
    val keyOrigin: String?,
    val usedThisHour: Int,
    val hourlyLimit: Int,
    val usedToday: Int,
    val dailyLimit: Int,
    /** Restantes informados pela própria API no último uso (cabeçalhos X-RateLimit-*). */
    val reportedRemainingHour: Int?,
    val reportedRemainingDay: Int?,
    /** Circuito aberto (fallback pausado) até este instante; null = fechado. */
    val circuitOpenUntil: Long?,
)

/** Chave e estado da API de backup (PokéWallet) para a tela de Ajustes. A chave nunca volta para a UI. */
interface CardDataBackupSettings {
    fun observeStatus(): kotlinx.coroutines.flow.Flow<BackupStatus>
    suspend fun saveKey(key: String)
    suspend fun clearKey()
}
