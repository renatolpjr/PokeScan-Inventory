package br.com.pokescan.inventory.domain.inventory.pricing

import kotlinx.coroutines.flow.Flow

enum class MarketPriceStatus { FOUND, NOT_FOUND, ERROR }

/** Preço de mercado (BRL) de uma carta em um idioma, como mostrado no app. */
data class MarketPrice(
    val tcgdexId: String,
    val languageCode: String,
    val status: MarketPriceStatus,
    val min: Double?,
    val avg: Double?,
    val max: Double?,
    val productUrl: String?,
    val fetchedAt: Long,
) {
    companion object {
        fun key(tcgdexId: String, languageCode: String) = "$tcgdexId|${languageCode.lowercase()}"
    }
}

/** Estado da atualização de preços em segundo plano. */
data class PriceUpdateState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
)

interface MarketPriceRepository {
    /** Todos os preços salvos, pela chave [MarketPrice.key]. */
    fun observePrices(): Flow<Map<String, MarketPrice>>

    fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPrice?>

    /** Busca agora (respeitando o limite da API) o preço de uma carta. */
    suspend fun refresh(tcgdexId: String, languageCode: String): MarketPrice?
}

interface PriceUpdateScheduler {
    /**
     * Atualiza em segundo plano os preços do inventário. [force] = todas as cartas; senão só as
     * sem preço ou com preço com mais de 7 dias.
     */
    fun updateInventoryPrices(force: Boolean)

    fun observeState(): Flow<PriceUpdateState>
}

/** Token opcional do MYP Cards (sobe o limite de 10 para 60 consultas por minuto). */
interface MypCardsTokenRepository {
    fun observeHasToken(): Flow<Boolean>
    suspend fun save(token: String)
    suspend fun clear()
}
