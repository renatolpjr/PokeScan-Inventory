package br.com.pokescan.inventory.vision.opencv

import android.graphics.Matrix
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface

/**
 * Rotações aplicadas à foto antes do recorte (EXIF e "deixar em retrato"). O pré-processamento e a
 * releitura do rodapé usam as mesmas matrizes: a primeira para levar o recorte de volta aos pixels
 * do arquivo, a segunda para deixar em pé a região lida da foto original.
 */
object ImageOrientation {

    /** Matriz da orientação EXIF (sem translação); null quando a foto já está em pé. */
    fun exifMatrix(orientation: Int): Matrix? {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return null
        }
        return matrix
    }

    /** Rotação de paisagem para retrato (sentido horário), como no pré-processamento. */
    fun portraitMatrix(): Matrix = Matrix().apply { postRotate(90f) }

    /** Só as rotações/espelhamentos (para `Bitmap.createBitmap`, que já desloca o resultado). */
    fun uprightRotation(exifOrientation: Int, rotatedToPortrait: Boolean): Matrix? {
        val exif = exifMatrix(exifOrientation)
        if (exif == null && !rotatedToPortrait) return null
        val total = exif ?: Matrix()
        if (rotatedToPortrait) total.postConcat(portraitMatrix())
        return total
    }

    /**
     * Matriz completa dos pixels decodificados (largura [width] × altura [height]) para a imagem em
     * pé, com a mesma translação que `Bitmap.createBitmap(src, 0, 0, w, h, m, true)` aplica.
     */
    fun decodedToUpright(exifOrientation: Int, width: Int, height: Int, rotatedToPortrait: Boolean): Matrix {
        val total = Matrix()
        var w = width.toFloat()
        var h = height.toFloat()
        exifMatrix(exifOrientation)?.let { exif ->
            val step = withTranslation(exif, w, h)
            total.postConcat(step.first)
            w = step.second.width()
            h = step.second.height()
        }
        if (rotatedToPortrait) total.postConcat(withTranslation(portraitMatrix(), w, h).first)
        return total
    }

    private fun withTranslation(matrix: Matrix, width: Float, height: Float): Pair<Matrix, RectF> {
        val bounds = RectF(0f, 0f, width, height)
        val full = Matrix(matrix)
        full.mapRect(bounds)
        full.postTranslate(-bounds.left, -bounds.top)
        return full to bounds
    }
}
