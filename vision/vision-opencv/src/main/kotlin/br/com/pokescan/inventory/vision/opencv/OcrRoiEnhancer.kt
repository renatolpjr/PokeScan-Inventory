package br.com.pokescan.inventory.vision.opencv

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Variantes de uma região pequena com texto (o rodapé) para uma nova tentativa de OCR quando a
 * imagem original não deu leitura. Não são usadas na carta inteira: com OCR neural, CLAHE ou
 * binarização como passo fixo não ajudam (e às vezes atrapalham); numa faixa pequena e só como
 * segunda tentativa, recuperam texto sob reflexo, sombra ou sobre textura holo.
 *
 * Ordem medida em fotos reais (tools/recognition-eval/footer_eval.py): CLAHE leu `CSV95C 246/208`
 * onde a imagem original leu `CSV950246`; inversão ajuda em texto claro sobre faixa escura.
 */
object OcrRoiEnhancer {

    private val ready: Boolean by lazy { runCatching { OpenCVLoader.initLocal() }.getOrDefault(false) }

    /** Nome da variante → geração preguiçosa (só roda se a anterior não leu o rodapé). */
    fun variants(): List<Pair<String, (Bitmap) -> Bitmap?>> = listOf(
        "clahe" to this::clahe,
        "invertida" to this::inverted,
        "binarizada" to this::binarized,
    )

    /** Equalização adaptativa de contraste no canal de luminosidade (Lab), cores preservadas. */
    fun clahe(source: Bitmap): Bitmap? = withMats(source) { rgba ->
        val rgb = Mat()
        val lab = Mat()
        val channels = mutableListOf<Mat>()
        try {
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, channels)
            val clahe = Imgproc.createCLAHE(CLAHE_CLIP, Size(CLAHE_TILES, CLAHE_TILES))
            clahe.apply(channels[0], channels[0])
            Core.merge(channels, lab)
            Imgproc.cvtColor(lab, rgb, Imgproc.COLOR_Lab2RGB)
            toBitmap(rgb)
        } finally {
            rgb.release()
            lab.release()
            channels.forEach { it.release() }
        }
    }

    /** Tons de cinza invertidos: texto claro sobre faixa escura vira texto escuro sobre claro. */
    fun inverted(source: Bitmap): Bitmap? = withMats(source) { rgba ->
        val gray = Mat()
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Core.bitwise_not(gray, gray)
            toBitmap(gray)
        } finally {
            gray.release()
        }
    }

    /** Limiar adaptativo com janela do tamanho de uma letra (~40 px por linha): separa texto da textura. */
    fun binarized(source: Bitmap): Bitmap? = withMats(source) { rgba ->
        val gray = Mat()
        val binary = Mat()
        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.adaptiveThreshold(
                gray, binary, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, BLOCK_SIZE, THRESHOLD_C,
            )
            toBitmap(binary)
        } finally {
            gray.release()
            binary.release()
        }
    }

    private inline fun withMats(source: Bitmap, block: (Mat) -> Bitmap): Bitmap? {
        if (!ready) return null
        val rgba = Mat()
        return try {
            val argb = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
            Utils.bitmapToMat(argb, rgba)
            block(rgba)
        } catch (e: Exception) {
            null
        } finally {
            rgba.release()
        }
    }

    private fun toBitmap(mat: Mat): Bitmap {
        val out = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(mat, out)
        return out
    }

    private const val CLAHE_CLIP = 2.0
    private const val CLAHE_TILES = 8.0
    private const val BLOCK_SIZE = 31
    private const val THRESHOLD_C = 10.0
}
