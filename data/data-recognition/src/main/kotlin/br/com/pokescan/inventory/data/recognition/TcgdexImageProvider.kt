package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.common.runCatchingCancellable
import br.com.pokescan.inventory.core.network.TcgdexApi
import br.com.pokescan.inventory.domain.recognition.CandidateImageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

class TcgdexImageProvider @Inject constructor(
    private val api: TcgdexApi,
    private val okHttpClient: OkHttpClient,
) : CandidateImageProvider {

    override suspend fun getLowResImageBytes(tcgdexId: String, language: String): ByteArray? {
        val detail = runCatchingCancellable { api.getCardDetail(language, tcgdexId) }.getOrNull() ?: return null
        val baseUrl = detail.image ?: return null
        val imageUrl = if (baseUrl.endsWith(".webp")) baseUrl else "$baseUrl/low.webp"

        val request = Request.Builder().url(imageUrl).get().build()
        // execute() é bloqueante: roda no pool de IO, não na thread do worker.
        return withContext(Dispatchers.IO) {
            runCatchingCancellable {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.bytes()
                }
            }.getOrNull()
        }
    }
}
