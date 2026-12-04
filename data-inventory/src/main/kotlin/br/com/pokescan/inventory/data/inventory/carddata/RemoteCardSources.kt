package br.com.pokescan.inventory.data.inventory.carddata

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.network.PokeWalletApi
import br.com.pokescan.inventory.core.network.TcgdexApi
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.carddata.BackupCardSource
import br.com.pokescan.inventory.domain.inventory.carddata.CardKeyNormalizer
import br.com.pokescan.inventory.domain.inventory.carddata.CardLookupKey
import br.com.pokescan.inventory.domain.inventory.carddata.FailureKind
import br.com.pokescan.inventory.domain.inventory.carddata.FetchOutcome
import br.com.pokescan.inventory.domain.inventory.carddata.PrimaryCardSource
import br.com.pokescan.inventory.domain.inventory.carddata.RemoteResult
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.io.InterruptedIOException

/** TCGdex pelo cliente rápido (timeout de 4 s). */
class TcgdexPrimaryCardSource(
    private val api: TcgdexApi,
    private val clock: ClockProvider,
) : PrimaryCardSource {

    override suspend fun fetch(tcgdexId: String, languageCode: String): RemoteResult = guarded {
        // Carta baixada da PokéWallet (id `pw-...`): a TCGdex não a conhece.
        if (CatalogSources.isPokeWallet(tcgdexId)) return@guarded RemoteResult(FetchOutcome.NotFound)
        val dto = api.getCardDetail(languageCode, tcgdexId)
        RemoteResult(FetchOutcome.Found(TcgdexCardAdapter.toCardData(dto, languageCode, clock.now())))
    }
}

/**
 * PokéWallet: pelo id já conhecido (`GET /cards/{id}`) ou pela busca "SIGLA NÚMERO"
 * (`GET /search?q=CRI 041`), escolhendo o resultado com [PokeWalletCardAdapter.pickBest].
 * Uma chamada por consulta (a cota do plano gratuito é 100/hora).
 */
class PokeWalletBackupCardSource(
    private val api: PokeWalletApi,
    private val keyProvider: () -> String?,
    private val clock: ClockProvider,
) : BackupCardSource {

    override val isConfigured: Boolean get() = !keyProvider().isNullOrBlank()

    override suspend fun fetch(
        key: CardLookupKey,
        tcgdexId: String,
        languageCode: String,
        knownExternalId: String?,
    ): RemoteResult {
        if (!isConfigured) return RemoteResult(FetchOutcome.Failed(FailureKind.NOT_CONFIGURED, "sem chave da PokéWallet"))
        val externalId = knownExternalId ?: CatalogSources.externalId(tcgdexId)
        if (externalId != null) {
            return guarded {
                val response = api.getCard(externalId)
                fromResponse(response) { dto ->
                    FetchOutcome.Found(PokeWalletCardAdapter.toCardData(dto, tcgdexId, languageCode, clock.now()))
                }
            }
        }
        val query = CardKeyNormalizer.searchQuery(key)
            ?: return RemoteResult(FetchOutcome.Failed(FailureKind.OTHER, "sem sigla/nome para a busca"))
        return guarded {
            val response = api.search(query.take(100), limit = 20)
            fromResponse(response) { body ->
                val best = PokeWalletCardAdapter.pickBest(body.results, key)
                if (best == null) {
                    FetchOutcome.NotFound
                } else {
                    FetchOutcome.Found(PokeWalletCardAdapter.toCardData(best, tcgdexId, languageCode, clock.now()))
                }
            }
        }
    }

    private fun <T> fromResponse(response: Response<T>, onBody: (T) -> FetchOutcome): RemoteResult {
        val hour = response.headers()["X-RateLimit-Remaining-Hour"]?.toIntOrNull()
        val day = response.headers()["X-RateLimit-Remaining-Day"]?.toIntOrNull()
        val body = response.body()
        val outcome = when {
            response.isSuccessful && body != null -> onBody(body)
            response.isSuccessful -> FetchOutcome.Failed(FailureKind.OTHER, "resposta vazia")
            else -> outcomeForHttp(response.code())
        }
        return RemoteResult(outcome, remainingHour = hour, remainingDay = day)
    }
}

/** Traduz HTTP para o resultado: 404/400 = não encontrada; 429; 401/403; 5xx. */
internal fun outcomeForHttp(code: Int): FetchOutcome = when (code) {
    404, 400 -> FetchOutcome.NotFound
    429 -> FetchOutcome.Failed(FailureKind.RATE_LIMITED, "HTTP 429")
    401, 403 -> FetchOutcome.Failed(FailureKind.UNAUTHORIZED, "HTTP $code")
    in 500..599 -> FetchOutcome.Failed(FailureKind.SERVER, "HTTP $code")
    else -> FetchOutcome.Failed(FailureKind.OTHER, "HTTP $code")
}

/** Executa a chamada convertendo exceções de rede/HTTP em [FetchOutcome.Failed]/[FetchOutcome.NotFound]. */
internal suspend fun guarded(block: suspend () -> RemoteResult): RemoteResult = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    RemoteResult(outcomeForHttp(e.code()))
} catch (e: InterruptedIOException) {
    // SocketTimeoutException e o callTimeout do OkHttp caem aqui.
    RemoteResult(FetchOutcome.Failed(FailureKind.TIMEOUT, e.javaClass.simpleName))
} catch (e: IOException) {
    RemoteResult(FetchOutcome.Failed(FailureKind.NETWORK, e.javaClass.simpleName))
} catch (e: Exception) {
    RemoteResult(FetchOutcome.Failed(FailureKind.OTHER, "${e.javaClass.simpleName}: ${e.message}".take(200)))
}
