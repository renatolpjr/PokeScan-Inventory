package br.com.pokescan.inventory.data.recognition

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.runCatchingCancellable
import br.com.pokescan.inventory.domain.recognition.NameRegionReader
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.vision.opencv.OcrImageFilters
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * OCR por ROI do nome: recorta a faixa fixa do topo da carta endireitada (layout padrão do TCG:
 * nome à esquerda, PS/HP à direita), amplia ([UPSCALE]×, bicúbica), aplica nitidez e lê só essa faixa.
 */
class RoiNameReader @Inject constructor(
    private val ocrExtractor: OcrExtractor,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : NameRegionReader {

    override suspend fun read(image: CroppedCardImage, language: String): OcrFields? {
        val region = withContext(ioDispatcher) { nameBand(image) } ?: return null
        val read = runCatchingCancellable { ocrExtractor.extractName(region, language) }
            .onFailure { Log.w(TAG, "OCR da faixa do nome falhou", it) }
            .getOrNull() ?: return null
        Log.d(TAG, "nome_roi lido=\"${read.cardName ?: "-"}\" hp=${read.hp ?: "-"}")
        return read.takeIf { it.cardName != null }
    }

    private fun nameBand(image: CroppedCardImage): CroppedCardImage? {
        val card = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size) ?: return null
        try {
            val top = (card.height * BAND_TOP).roundToInt()
            val height = (card.height * (BAND_BOTTOM - BAND_TOP)).roundToInt().coerceAtMost(card.height - top)
            if (height < MIN_SIDE || card.width < MIN_SIDE) return null
            val band = Bitmap.createBitmap(card, 0, top, card.width, height)
            val ready = OcrImageFilters.forOcr(band, UPSCALE)
            if (ready !== band) band.recycle()
            try {
                val output = ByteArrayOutputStream()
                ready.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
                return CroppedCardImage(bytes = output.toByteArray(), width = ready.width, height = ready.height)
            } finally {
                ready.recycle()
            }
        } finally {
            card.recycle()
        }
    }

    internal companion object {
        const val TAG = "PokeScanRecognition"

        /** Faixa do nome em fração da altura da carta (0 = topo). */
        const val BAND_TOP = 0.015
        const val BAND_BOTTOM = 0.12
        const val UPSCALE = 2.5
        private const val MIN_SIDE = 8
        private const val JPEG_QUALITY = 95
    }
}
