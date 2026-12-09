package br.com.pokescan.inventory.domain.inventory.pricing

import br.com.pokescan.inventory.core.model.MarketPriceField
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
    /** Valor do campo escolhido em Configurações (mínimo, médio ou máximo). */
    fun valueFor(field: MarketPriceField): Double? = when (field) {
        MarketPriceField.NONE -> null
        MarketPriceField.MIN -> min
        MarketPriceField.AVG -> avg
        MarketPriceField.MAX -> max
    }

    companion object {
        fun key(tcgdexId: String, languageCode: String) = "$tcgdexId|${languageCode.lowercase()}"
    }
}

/** Estado da atualização de preços em segundo plano. */
data class PriceUpdateState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    /** Carta sendo consultada agora. */
    val current: String? = null,
) {
    /** 0..1, ou null quando ainda não se sabe o total. */
    val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
}

interface MarketPriceRepository {
    /** Todos os preços salvos, pela chave [MarketPrice.key]. */
    fun observePrices(): Flow<Map<String, MarketPrice>>

    fun observePrice(tcgdexId: String, languageCode: String): Flow<MarketPrice?>

    /**
     * Busca agora (respeitando o limite da API) o preço de uma carta e preenche o preço de venda
     * dos itens dela que não têm preço digitado, com o campo escolhido em Configurações.
     */
    suspend fun refresh(tcgdexId: String, languageCode: String): MarketPrice?

    /**
     * Botão "Atualizar preço" do detalhe: busca o preço e sobrescreve o preço de venda deste
     * item com o campo escolhido. Devolve o preço aplicado (null se não houver).
     */
    suspend fun refreshForItem(itemId: String): Double? = null

    /**
     * A identificação do item mudou (outra carta, ou a numeração corrigida): esquece o produto e o
     * link do MYP guardados para [tcgdexId] e busca de novo com os dados atuais.
     */
    suspend fun refreshAfterCorrection(tcgdexId: String, languageCode: String): MarketPrice? =
        refresh(tcgdexId, languageCode)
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
