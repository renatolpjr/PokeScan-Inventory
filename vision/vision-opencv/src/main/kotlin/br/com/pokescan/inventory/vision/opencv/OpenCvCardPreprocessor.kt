package br.com.pokescan.inventory.vision.opencv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import br.com.pokescan.inventory.domain.recognition.CardPreprocessor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.logging.Logger
import javax.inject.Inject
import kotlin.math.roundToInt

class OpenCvCardPreprocessor : CardPreprocessor {

    private val context: Context
    private val initializer: OpenCvInitializer
    private val perspectiveProcessor: OpenCvPerspectiveProcessor

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        this.context = context
        this.initializer = DefaultOpenCvInitializer()
        this.perspectiveProcessor = DefaultOpenCvPerspectiveProcessor()
    }

    internal constructor(
        context: Context,
        initializer: OpenCvInitializer,
        perspectiveProcessor: OpenCvPerspectiveProcessor,
    ) {
        this.context = context
        this.initializer = initializer
        this.perspectiveProcessor = perspectiveProcessor
    }

    private val opencvReady: Boolean by lazy {
        val ready = initializer.isReady()
        if (!ready) {
            logger.warning("OpenCV nativo indisponível. Será usado fallback de crop central.")
        }
        ready
    }

    override suspend fun preprocess(input: RecognitionInput): CroppedCardImage? = withContext(Dispatchers.Default) {
        preprocessBlocking(input)
    }

    private fun preprocessBlocking(input: RecognitionInput): CroppedCardImage? {
        val bitmap = decodeBitmap(input.uri) ?: return null
        val oriented = ensurePortrait(applyExifOrientation(bitmap, readExifOrientation(input.uri)))

        if (opencvReady) {
            val warpedAttempt = runCatching {
                perspectiveProcessor.detectAndWarp(
                    bitmap = oriented,
                    targetRatio = CARD_RATIO.toDouble(),
                    minAreaRatio = MIN_AREA_RATIO,
                )
            }.getOrNull()

            if (warpedAttempt != null) {
                val warped = warpedAttempt.warpedBitmap
                val bytes = warped.toJpegBytes(quality = 90)
                return CroppedCardImage(
                    bytes = bytes,
                    width = warped.width,
                    height = warped.height,
                    preprocessPath = warpedAttempt.strategy,
                    areaRatio = warpedAttempt.contourArea / (oriented.width.toDouble() * oriented.height),
                    // Se o contorno for a moldura da ilustração (reflexo do holo apaga a borda da
                    // carta), o OCR do recorte sai vazio: o motor tenta este recorte central.
                    alternative = centerCrop(oriented, opencvReady = true),
                )
            }
        }

        return centerCrop(oriented, opencvReady)
    }

    private fun centerCrop(oriented: Bitmap, opencvReady: Boolean): CroppedCardImage {
        val cropped = cropCenterByCardRatio(oriented, CARD_RATIO)
        val bytes = cropped.toJpegBytes(quality = 90)
        return CroppedCardImage(
            bytes = bytes,
            width = cropped.width,
            height = cropped.height,
            preprocessPath = OpenCvPreprocessDecision.choosePath(opencvReady = opencvReady, hasWarp = false),
        )
    }

    /**
     * Decodifica com inSampleSize para que o maior lado fique perto de [MAX_DECODE_SIDE].
     * Uma foto de 12 MP em ARGB ocupa ~48 MB; reduzida fica em ~5 MB, evitando OOM no worker.
     */
    private fun decodeBitmap(uriText: String): Bitmap? {
        val uri = Uri.parse(uriText)
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Com inJustDecodeBounds o decodeStream SEMPRE devolve null (só preenche outWidth/outHeight):
        // o resultado não pode ser usado como sinal de falha.
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_SIDE)
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun readExifOrientation(uriText: String): Int = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uriText))?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun ensurePortrait(bitmap: Bitmap): Bitmap {
        if (bitmap.height >= bitmap.width) return bitmap
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun cropCenterByCardRatio(bitmap: Bitmap, targetRatio: Float): Bitmap {
        val imageRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val (cropWidth, cropHeight) = if (imageRatio > targetRatio) {
            val width = (bitmap.height * targetRatio).roundToInt()
            width to bitmap.height
        } else {
            val height = (bitmap.width / targetRatio).roundToInt()
            bitmap.width to height
        }
        val left = ((bitmap.width - cropWidth) / 2).coerceAtLeast(0)
        val top = ((bitmap.height - cropHeight) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(bitmap, left, top, cropWidth, cropHeight)
    }

    private fun Bitmap.toJpegBytes(quality: Int): ByteArray {
        val output = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.JPEG, quality, output)
        return output.toByteArray()
    }

    internal companion object {
        const val MAX_DECODE_SIDE = 1600

        /** Maior potência de 2 que mantém o maior lado >= [maxSide]. */
        fun calculateInSampleSize(width: Int, height: Int, maxSide: Int): Int {
            var sample = 1
            var longest = maxOf(width, height)
            while (longest / 2 >= maxSide) {
                longest /= 2
                sample *= 2
            }
            return sample
        }

        const val CARD_RATIO = 63f / 88f
        const val MIN_AREA_RATIO = 0.12
        val logger: Logger = Logger.getLogger(OpenCvCardPreprocessor::class.java.simpleName)
    }
}
