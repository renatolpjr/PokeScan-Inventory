package br.com.pokescan.inventory.domain.inventory.pricing

/** Resultado de uma chamada ao MYP Cards. */
sealed interface MypLookup {
    data class Found(val product: MypProduct) : MypLookup
    data object NotFound : MypLookup
    /** Rede, limite de requisições, erro 5xx... Não ensina nada sobre o formato. */
    data class Failed(val reason: String) : MypLookup
}

/** Acesso à API do MYP Cards (implementado com Retrofit na camada de dados). */
interface MypCardsGateway {
    suspend fun productByCode(cardCode: String): MypLookup
    suspend fun productById(internalCode: Long): MypLookup
    /** `null` em caso de falha (rede, limite); lista vazia quando a busca não acha nada. */
    suspend fun searchByName(name: String): List<MypProduct>?
}

/** O que o app já sabe sobre uma coleção da TCGdex no MYP Cards. */
data class MypSetKnowledge(
    val setId: String,
    val editionCode: String?,
    val format: MypCodeFormat?,
    val successes: Int = 0,
    val failures: Int = 0,
)

/** Memória do aprendizado de formatos, por coleção (Room na camada de dados). */
interface MypSetFormatStore {
    suspend fun get(setId: String): MypSetKnowledge?
    suspend fun recordSuccess(setId: String, editionCode: String?, format: MypCodeFormat)
    suspend fun recordFailure(setId: String)
}

/** Carta a precificar, com os dados do catálogo TCGdex. */
data class PriceTarget(
    val tcgdexId: String,
    val setId: String,
    val localId: String,
    /** Total impresso no rodapé (cardCount.official). */
    val printedTotal: Int?,
    /** Sigla impressa segundo a TCGdex (abbreviation.official). */
    val printedCode: String?,
    /** Nomes para a busca por nome (o MYP aceita o nome exato em português ou inglês). */
    val names: List<String>,
    /** ID do produto no MYP já encontrado antes (atualização de preço = 1 chamada). */
    val knownProductId: Long? = null,
)

sealed interface PriceResolution {
    val attempts: List<String>

    data class Found(val product: MypProduct, val via: String, override val attempts: List<String>) : PriceResolution
    data class NotFound(override val attempts: List<String>) : PriceResolution
    data class Failed(val reason: String, override val attempts: List<String>) : PriceResolution
}

/**
 * Encontra a carta no MYP Cards tentando, em ordem:
 * 1. o produto já encontrado antes (ID interno);
 * 2. o formato de código aprendido para a coleção (1 chamada);
 * 3. a busca por nome, que devolve o código exato e ensina o formato da coleção;
 * 4. as variações de zeros à esquerda (`041/086`, `41/86`, `041/86`, `41/086`, sem total).
 *
 * Cada acerto grava o formato da coleção; assim as próximas cartas dela custam 1 chamada.
 */
class MypPriceResolver(
    private val gateway: MypCardsGateway,
    private val store: MypSetFormatStore,
    private val maxCodeAttempts: Int = 5,
) {

    suspend fun resolve(target: PriceTarget): PriceResolution {
        val attempts = mutableListOf<String>()

        target.knownProductId?.let { id ->
            attempts += "id:$id"
            when (val result = gateway.productById(id)) {
                is MypLookup.Found -> return PriceResolution.Found(result.product, "id", attempts)
                is MypLookup.Failed -> return PriceResolution.Failed(result.reason, attempts)
                MypLookup.NotFound -> Unit
            }
        }

        val knowledge = store.get(target.setId)
        val editionCode = knowledge?.editionCode ?: target.printedCode
        val tried = mutableSetOf<String>()

        // 2. Formato aprendido: só o primeiro candidato (o mais provável).
        knowledge?.format?.let { format ->
            val code = MypCardCodes.candidates(target.localId, target.printedTotal, null, format, 1).firstOrNull()
            if (code != null) {
                tried += code
                attempts += code
                when (val result = gateway.productByCode(code)) {
                    is MypLookup.Found -> return found(target, result.product, editionCode, "formato aprendido", attempts)
                    is MypLookup.Failed -> return PriceResolution.Failed(result.reason, attempts)
                    MypLookup.NotFound -> Unit
                }
            }
        }

        // 3. Busca por nome.
        val editionCodes = listOfNotNull(knowledge?.editionCode, target.printedCode).distinct()
        for (name in target.names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
            attempts += "nome:$name"
            val results = gateway.searchByName(name)
                ?: return PriceResolution.Failed("falha na busca por nome", attempts)
            val pick = MypCardCodes.pickFromSearch(
                results = results,
                localId = target.localId,
                printedTotal = target.printedTotal,
                editionCodes = editionCodes,
                learnedPrefix = knowledge?.format?.prefix,
            )
            if (pick != null) return found(target, pick, pick.editionCode ?: editionCode, "busca por nome", attempts)
        }

        // 4. Variações do código.
        val candidates = MypCardCodes.candidates(
            localId = target.localId,
            printedTotal = target.printedTotal,
            editionCode = editionCode,
            learned = knowledge?.format,
            maxCandidates = maxCodeAttempts + tried.size,
        ).filterNot { it in tried }.take(maxCodeAttempts)
        for (code in candidates) {
            attempts += code
            when (val result = gateway.productByCode(code)) {
                is MypLookup.Found -> return found(target, result.product, editionCode, "variação do código", attempts)
                is MypLookup.Failed -> return PriceResolution.Failed(result.reason, attempts)
                MypLookup.NotFound -> Unit
            }
        }

        store.recordFailure(target.setId)
        return PriceResolution.NotFound(attempts)
    }

    private suspend fun found(
        target: PriceTarget,
        product: MypProduct,
        editionCode: String?,
        via: String,
        attempts: List<String>,
    ): PriceResolution.Found {
        MypCardCodes.learn(product.cardCode, target.localId)?.let { format ->
            val previous = store.get(target.setId)?.format
            store.recordSuccess(target.setId, product.editionCode ?: editionCode, MypCardCodes.merge(previous, format))
        }
        return PriceResolution.Found(product, via, attempts)
    }
}
