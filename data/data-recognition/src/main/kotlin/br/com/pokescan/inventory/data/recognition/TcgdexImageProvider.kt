package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.common.runCatchingCancellable
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRequest
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import br.com.pokescan.inventory.domain.recognition.CandidateImageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Named

/**
 * Imagem em baixa resolução da candidata (para a similaridade visual). A URL vem do
 * [CardDataRepository]: primeiro o catálogo local (sem chamada de rede), depois a TCGdex com
 * timeout curto.
 *
 * A busca de *dados* na PokéWallet fica de fora ([CardDataRequest.allowBackup] = false). Já as
 * imagens das cartas baixadas da PokéWallet (`pw-...`) passam pelo cliente `cardImages`, que conta
 * cada download na cota; sem cota ele responde 429 sem ir à rede e a carta é decidida só pelo texto
 * (registrado nos Registros, no máximo uma vez a cada [LOG_INTERVAL_MS]).
 */
class TcgdexImageProvider @Inject constructor(
    private val cardDataRepository: CardDataRepository,
    @Named("cardImages") private val okHttpClient: OkHttpClient,
    private val logger: AppLogger,
) : CandidateImageProvider {

    @Volatile private var lastQuotaLog = 0L

    override suspend fun getLowResImageBytes(tcgdexId: String, language: String): ByteArray? {
        val result = cardDataRepository.getCard(
            CardDataRequest(tcgdexId = tcgdexId, languageCode = language, requireImage = true, allowBackup = false),
        ) ?: return null
        val imageUrl = result.data.imageUrl ?: return null

        val request = Request.Builder().url(imageUrl).get().build()
        // execute() é bloqueante: roda no pool de IO, não na thread do worker.
        var quotaMessage: String? = null
        val bytes = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                okHttpClient.newCall(request).execute().use { response ->
                    if (response.code == 429 && CatalogSources.isPokeWalletImage(imageUrl)) quotaMessage = response.message
                    if (!response.isSuccessful) null else response.body?.bytes()
                }
            }.getOrNull()
        }
        quotaMessage?.let { logQuota(tcgdexId, it) }
        return bytes
    }

    private suspend fun logQuota(tcgdexId: String, message: String) {
        val now = System.currentTimeMillis()
        if (now - lastQuotaLog < LOG_INTERVAL_MS) return
        lastQuotaLog = now
        logger.log(
            LogLevel.AVISO,
            LogType.RECONHECIMENTO,
            "Imagens da PokéWallet",
            "Sem cota para baixar a imagem das candidatas: a decisão fica só pelo texto",
            "$tcgdexId · $message",
        )
    }

    private companion object {
        const val LOG_INTERVAL_MS = 10 * 60 * 1000L
    }
}
