package br.com.pokescan.inventory.data.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.recognition.FooterReading
import br.com.pokescan.inventory.domain.recognition.FooterRefiner
import br.com.pokescan.inventory.domain.recognition.FooterRoiPlan
import br.com.pokescan.inventory.domain.recognition.FooterRoiPlanner
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.SourceGeometry
import br.com.pokescan.inventory.vision.opencv.ImageOrientation
import br.com.pokescan.inventory.vision.opencv.OcrImageFilters
import br.com.pokescan.inventory.vision.opencv.OcrRoiEnhancer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Relê o rodapé na foto original, em resolução máxima: decodifica só a região em volta da linha
 * da numeração (`BitmapRegionDecoder`, sem carregar a foto inteira), deixa em pé, amplia as letras
 * para ~40 px por linha, aplica nitidez e roda o OCR (o motor chama sempre, não só sem rodapé). Se o rodapé ainda não casar, tenta variantes de contraste
 * (CLAHE, invertida, binarizada) e para na primeira que confirmar o rodapé.
 */
class RoiFooterRefiner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ocrExtractor: OcrExtractor,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : FooterRefiner {

    override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading? {
        val source = image.source ?: return null
        val plan = FooterRoiPlanner.plan(fields.lines, image.width, image.height, source) ?: return null
        val region = withContext(ioDispatcher) { decodeUpright(source, plan) } ?: return null

        var best: FooterReading? = null
        var bestText: String? = null
        try {
            val original: (Bitmap) -> Bitmap? = { it }
            // 1ª passada: a região já ampliada (~40 px por linha) com nitidez; depois a original e
            // as variantes de contraste.
            val sharpened: (Bitmap) -> Bitmap? = { OcrImageFilters.sharpen(it) }
            val all = listOf("nitida" to sharpened, "original" to original) + OcrRoiEnhancer.variants()
            // Rodapé já lido na carta inteira (sigla fora do catálogo): só a passada com nitidez, e
            // só vale se confirmar o rodapé. Variantes de contraste trocavam leituras certas.
            val passes = if (fields.footerMatched) all.take(1) else all
            for ((name, make) in passes) {
                val variant = make(region) ?: continue
                val read = try {
                    ocrExtractor.extractFooter(variant.toCropped(), language)
                } finally {
                    if (variant !== region) variant.recycle()
                }
                Log.d(TAG, "rodape_roi variante=$name ancora=${plan.anchored} ok=${read.footerMatched} texto=\"${read.footerText}\"")
                if (read.footerMatched) return FooterReading(read, name)
                if (best == null && read.cardNumber != null) best = FooterReading(read, name)
                // Sem número: guarda o texto com mais dígitos só para mostrar o que foi lido.
                val text = read.footerText
                if (text != null && text.count { it.isDigit() } > (bestText?.count { it.isDigit() } ?: -1)) bestText = text
            }
        } finally {
            region.recycle()
        }
        if (fields.footerMatched) return null
        // Nada confirmou nem achou número: devolve só o texto lido (o motor não usa como sigla/número).
        return best ?: bestText?.let { FooterReading(OcrFields(footerText = it), "texto") }
    }

    /** Região da foto original na resolução do plano, já em pé e com ~40 px por linha. */
    private fun decodeUpright(source: SourceGeometry, plan: FooterRoiPlan): Bitmap? = runCatching {
        val uri = Uri.parse(source.uri)
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(stream)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(stream, false)
            } ?: return@use null
            try {
                val options = BitmapFactory.Options().apply { inSampleSize = plan.sampleSize }
                decoder.decodeRegion(Rect(plan.left, plan.top, plan.right, plan.bottom), options)
            } finally {
                decoder.recycle()
            }
        } ?: return@runCatching null

        val upright = ImageOrientation.uprightRotation(source.exifOrientation, source.rotatedToPortrait)?.let { matrix ->
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also { if (it !== raw) raw.recycle() }
        } ?: raw

        val width = (upright.width * plan.scale).roundToInt().coerceAtLeast(1)
        val height = (upright.height * plan.scale).roundToInt().coerceAtLeast(1)
        if (width == upright.width && height == upright.height) return@runCatching upright
        Bitmap.createScaledBitmap(upright, width, height, true).also { if (it !== upright) upright.recycle() }
    }.onFailure { Log.w(TAG, "Falha ao ler a região do rodapé na foto original", it) }.getOrNull()

    private fun Bitmap.toCropped(): CroppedCardImage {
        val output = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        return CroppedCardImage(bytes = output.toByteArray(), width = width, height = height)
    }

    private companion object {
        const val TAG = "PokeScanRecognition"
        const val JPEG_QUALITY = 95
    }
}
