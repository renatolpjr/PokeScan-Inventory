package br.com.pokescan.inventory.vision.opencv

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Pré-processamento de qualidade para o OCR: nitidez (máscara de desfoque, "unsharp mask") e
 * ampliação bicúbica de regiões com texto pequeno (numeração, sigla, nome).
 *
 * Funções puras sobre o bitmap: devolvem um bitmap novo (o chamador recicla os dois) ou null se o
 * OpenCV nativo não carregou — quem chama segue com a imagem original.
 */
object OcrImageFilters {

    private val ready: Boolean by lazy { runCatching { OpenCVLoader.initLocal() }.getOrDefault(false) }

    /**
     * Nitidez: `(1 + amount) · imagem − amount · desfoque(sigma)`. Realça as bordas das letras sem
     * binarizar (o OCR neural do ML Kit perde com binarização como passo fixo).
     */
    fun sharpen(source: Bitmap, amount: Double = DEFAULT_AMOUNT, sigma: Double = DEFAULT_SIGMA): Bitmap? {
        if (!ready || amount <= 0.0 || sigma <= 0.0) return null
        val src = Mat()
        val blurred = Mat()
        val out = Mat()
        return try {
            Utils.bitmapToMat(source.asArgb(), src)
            Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, out)
            out.toBitmap()
        } catch (e: Exception) {
            null
        } finally {
            src.release()
            blurred.release()
            out.release()
        }
    }

    /** Ampliação bicúbica por [factor] (> 1); limitada a [maxPixels] para não estourar memória. */
    fun upscale(source: Bitmap, factor: Double, maxPixels: Double = MAX_PIXELS): Bitmap? {
        if (!ready || factor <= 1.0) return null
        val limited = minOf(factor, kotlin.math.sqrt(maxPixels / (source.width.toDouble() * source.height)))
        if (limited <= 1.0) return null
        val src = Mat()
        val out = Mat()
        return try {
            Utils.bitmapToMat(source.asArgb(), src)
            Imgproc.resize(src, out, Size(source.width * limited, source.height * limited), 0.0, 0.0, Imgproc.INTER_CUBIC)
            out.toBitmap()
        } catch (e: Exception) {
            null
        } finally {
            src.release()
            out.release()
        }
    }

    /** Região de texto pronta para o OCR: amplia por [factor] e aplica nitidez. */
    fun forOcr(source: Bitmap, factor: Double): Bitmap {
        val up = upscale(source, factor)
        val base = up ?: source
        val sharp = sharpen(base)
        if (sharp != null && up != null) up.recycle()
        return sharp ?: base
    }

    private fun Bitmap.asArgb(): Bitmap = if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)

    private fun Mat.toBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(cols(), rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(this, bitmap)
        return bitmap
    }

    const val DEFAULT_AMOUNT = 1.0
    const val DEFAULT_SIGMA = 2.0

    private const val MAX_PIXELS = 4_000_000.0
}
