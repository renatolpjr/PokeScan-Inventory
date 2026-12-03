package br.com.pokescan.inventory.vision.fallback

import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import javax.inject.Inject

class PrivacySanitizer @Inject constructor() {

    fun minimizePayload(input: ByteArray): ByteArray {
        val bmp = BitmapFactory.decodeByteArray(input, 0, input.size) ?: return input
        val cropTop = (bmp.height * 0.18f).toInt().coerceAtLeast(0)
        val cropBottom = (bmp.height * 0.82f).toInt().coerceAtLeast(cropTop + 1)
        val cropHeight = (cropBottom - cropTop).coerceAtLeast(1)
        val cropped = android.graphics.Bitmap.createBitmap(bmp, 0, cropTop, bmp.width, cropHeight)
        val stream = ByteArrayOutputStream()
        cropped.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, stream)
        return stream.toByteArray()
    }
}
