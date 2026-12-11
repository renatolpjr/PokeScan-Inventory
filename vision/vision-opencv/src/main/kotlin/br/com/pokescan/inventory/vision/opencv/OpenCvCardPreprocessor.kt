package br.com.pokescan.inventory.vision.opencv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import br.com.pokescan.inventory.domain.recognition.CardPreprocessor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.RawPoint
import br.com.pokescan.inventory.domain.recognition.model.SourceGeometry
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
        val decoded = decodeBitmap(input.uri) ?: return null
        val bitmap = decoded.bitmap
        val exif = readExifOrientation(input.uri)
        val exifApplied = applyExifOrientation(bitmap, exif)
        val rotatedToPortrait = exifApplied.height < exifApplied.width
        val oriented = ensurePortrait(exifApplied)
        // Leva pontos da imagem em pé (reduzida) de volta aos pixels do arquivo original, para a
        // releitura do rodapé em resolução máxima.
        val toRaw = rawMapper(decoded, exif, rotatedToPortrait)
        fun geometry(corners: List<QuadPoint>): SourceGeometry? = toRaw?.let { map ->
            SourceGeometry(
                uri = input.uri,
                rawWidth = decoded.rawWidth,
                rawHeight = decoded.rawHeight,
                quad = corners.map(map),
                exifOrientation = exif,
                rotatedToPortrait = rotatedToPortrait,
            )
        }

        if (opencvReady) {
            val warpedAttempt = runCatching {
                perspectiveProcessor.detectAndWarp(
                    bitmap = oriented,
                    targetRatio = CARD_RATIO.toDouble(),
                    minAreaRatio = MIN_AREA_RATIO,
                )
            }.getOrNull()

            if (warpedAttempt != null) {
                // Sem nitidez na carta inteira: medido no emulador, o OCR leu 6% menos texto e marcou
                // escrita japonesa em mais cartas EN/PT. A nitidez fica nas ROIs ampliadas.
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
                    alternative = centerCrop(oriented, opencvReady = true, geometry = ::geometry),
                    source = geometry(warpedAttempt.orderedVertices),
                )
            }
        }

        return centerCrop(oriented, opencvReady, geometry = ::geometry)
    }

    private fun centerCrop(
        oriented: Bitmap,
        opencvReady: Boolean,
        geometry: (List<QuadPoint>) -> SourceGeometry?,
    ): CroppedCardImage {
        val (left, top, size) = centerCropRect(oriented, CARD_RATIO)
        val (cropWidth, cropHeight) = size
        val cropped = Bitmap.createBitmap(oriented, left, top, cropWidth, cropHeight)
        val bytes = cropped.toJpegBytes(quality = 90)
        return CroppedCardImage(
            bytes = bytes,
            width = cropped.width,
            height = cropped.height,
            preprocessPath = OpenCvPreprocessDecision.choosePath(opencvReady = opencvReady, hasWarp = false),
            source = geometry(
                listOf(
                    QuadPoint(left.toDouble(), top.toDouble()),
                    QuadPoint((left + cropWidth).toDouble(), top.toDouble()),
                    QuadPoint((left + cropWidth).toDouble(), (top + cropHeight).toDouble()),
                    QuadPoint(left.toDouble(), (top + cropHeight).toDouble()),
                ),
            ),
        )
    }

    /** Imagem em pé (reduzida) → pixels do arquivo; null se a matriz não for inversível. */
    private fun rawMapper(decoded: DecodedPhoto, exif: Int, rotatedToPortrait: Boolean): ((QuadPoint) -> RawPoint)? {
        val forward = ImageOrientation.decodedToUpright(exif, decoded.bitmapWidth, decoded.bitmapHeight, rotatedToPortrait)
        val inverse = Matrix()
        if (!forward.invert(inverse)) return null
        val scaleX = decoded.rawWidth.toDouble() / decoded.bitmapWidth
        val scaleY = decoded.rawHeight.toDouble() / decoded.bitmapHeight
        return { point ->
            val xy = floatArrayOf(point.x.toFloat(), point.y.toFloat())
            inverse.mapPoints(xy)
            RawPoint(
                (xy[0] * scaleX).coerceIn(0.0, decoded.rawWidth.toDouble()),
                (xy[1] * scaleY).coerceIn(0.0, decoded.rawHeight.toDouble()),
            )
        }
    }

    private class DecodedPhoto(val bitmap: Bitmap, val rawWidth: Int, val rawHeight: Int) {
        // Guardados antes das rotações (que podem reciclar o bitmap decodificado).
        val bitmapWidth = bitmap.width
        val bitmapHeight = bitmap.height
    }

    /**
     * Decodifica com inSampleSize para que o maior lado fique perto de [MAX_DECODE_SIDE].
     * Uma foto de 12 MP em ARGB ocupa ~48 MB; reduzida fica em ~5 MB, evitando OOM no worker.
     */
    private fun decodeBitmap(uriText: String): DecodedPhoto? {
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
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return DecodedPhoto(bitmap, bounds.outWidth, bounds.outHeight)
    }

    private fun readExifOrientation(uriText: String): Int = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uriText))?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = ImageOrientation.exifMatrix(orientation) ?: return bitmap
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun ensurePortrait(bitmap: Bitmap): Bitmap {
        if (bitmap.height >= bitmap.width) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, ImageOrientation.portraitMatrix(), true)
    }

    /** Retângulo central na proporção da carta: (esquerda, topo, (largura, altura)). */
    private fun centerCropRect(bitmap: Bitmap, targetRatio: Float): Triple<Int, Int, Pair<Int, Int>> {
        val imageRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val (cropWidth, cropHeight) = if (imageRatio > targetRatio) {
            val width = (bitmap.height * targetRatio).roundToInt().coerceAtMost(bitmap.width)
            width to bitmap.height
        } else {
            val height = (bitmap.width / targetRatio).roundToInt().coerceAtMost(bitmap.height)
            bitmap.width to height
        }
        val left = ((bitmap.width - cropWidth) / 2).coerceAtLeast(0)
        val top = ((bitmap.height - cropHeight) / 2).coerceAtLeast(0)
        return Triple(left, top, cropWidth to cropHeight)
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
