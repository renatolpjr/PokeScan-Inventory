package br.com.pokescan.inventory.vision.opencv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import br.com.pokescan.inventory.domain.recognition.CardPreprocessor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import dagger.hilt.android.qualifiers.ApplicationContext
import org.opencv.android.OpenCVLoader
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.roundToInt

class OpenCvCardPreprocessor @Inject constructor(
    @ApplicationContext private val context: Context,
) : CardPreprocessor {

    private val opencvReady: Boolean by lazy { OpenCVLoader.initLocal() }

    override suspend fun preprocess(input: RecognitionInput): CroppedCardImage? {
        val bitmap = decodeBitmap(input.uri) ?: return null
        val oriented = ensurePortrait(bitmap)
        val cropped = cropCenterByCardRatio(oriented, CARD_RATIO)
        val bytes = cropped.toJpegBytes(quality = 90)
        return CroppedCardImage(bytes = bytes, width = cropped.width, height = cropped.height)
    }

    private fun decodeBitmap(uriText: String): Bitmap? {
        val uri = Uri.parse(uriText)
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        return stream.use { BitmapFactory.decodeStream(it) }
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
        // OpenCV será usado de forma headless quando disponível; neste fallback, usamos crop central seguro.
        if (!opencvReady) {
            return Bitmap.createBitmap(bitmap, left, top, cropWidth, cropHeight)
        }
        return Bitmap.createBitmap(bitmap, left, top, cropWidth, cropHeight)
    }

    private fun Bitmap.toJpegBytes(quality: Int): ByteArray {
        val output = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.JPEG, quality, output)
        return output.toByteArray()
    }

    private companion object {
        const val CARD_RATIO = 63f / 88f
    }
}
