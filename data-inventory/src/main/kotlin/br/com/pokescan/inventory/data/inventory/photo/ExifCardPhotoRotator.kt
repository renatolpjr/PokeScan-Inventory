package br.com.pokescan.inventory.data.inventory.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.inventory.photo.CardPhotoRotator
import br.com.pokescan.inventory.domain.inventory.photo.PhotoRotationResult
import br.com.pokescan.inventory.domain.inventory.photo.normalizeRotation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gira o arquivo da foto da carta.
 *
 * 1. Copia a foto para um arquivo temporário e gira **pela orientação EXIF** (JPEG/PNG/WebP): os
 *    pixels não são recomprimidos, então não há perda de qualidade. `ExifInterface.rotate` soma o
 *    giro à orientação que a foto já tinha, então ela nunca é girada duas vezes.
 * 2. Formato sem EXIF gravável (ex.: HEIC): decodifica já com a orientação aplicada, gira os pixels
 *    e grava JPEG [JPEG_QUALITY] com orientação normal.
 * 3. Grava de volta no original. Sem permissão de escrita (pasta escolhida só para leitura), grava
 *    uma cópia em `files/fotos` e devolve [PhotoRotationResult.SavedCopy] para o item apontar para ela.
 */
@Singleton
class ExifCardPhotoRotator @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : CardPhotoRotator {

    override suspend fun rotate(uri: String, degrees: Int): PhotoRotationResult = withContext(ioDispatcher) {
        val graus = normalizeRotation(degrees)
        if (graus == 0) return@withContext PhotoRotationResult.Saved(uri)
        val origem = Uri.parse(uri)
        val temp = File.createTempFile("giro_", ".img", context.cacheDir)
        try {
            val copiou = runCatching {
                openInput(origem)?.use { input -> temp.outputStream().use { input.copyTo(it) } } != null
            }.getOrDefault(false)
            if (!copiou || temp.length() == 0L) {
                return@withContext PhotoRotationResult.Failed("Não foi possível abrir a foto.")
            }
            val girou = rotateFile(temp, graus)
            if (!girou) return@withContext PhotoRotationResult.Failed("Este formato de foto não pode ser girado.")

            if (writeBack(origem, temp)) {
                PhotoRotationResult.Saved(uri)
            } else {
                val copia = copyToAppStorage(temp, origem)
                    ?: return@withContext PhotoRotationResult.Failed("Sem permissão para gravar a foto.")
                PhotoRotationResult.SavedCopy(Uri.fromFile(copia).toString())
            }
        } finally {
            temp.delete()
        }
    }

    /** Gira [file] no lugar: EXIF quando der, senão recodifica. */
    internal fun rotateFile(file: File, degrees: Int): Boolean =
        rotateByExif(file, degrees) || rotateByReencoding(file, degrees)

    private fun rotateByExif(file: File, degrees: Int): Boolean = runCatching {
        val exif = ExifInterface(file)
        // Orientação ausente ou 0 (indefinida): `rotate` não gira a partir dela, então vira "normal".
        val atual = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
        if (atual !in ExifInterface.ORIENTATION_NORMAL..ExifInterface.ORIENTATION_ROTATE_270) {
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        }
        exif.rotate(degrees)
        exif.saveAttributes()
        true
    }.getOrDefault(false)

    private fun rotateByReencoding(file: File, degrees: Int): Boolean = runCatching {
        val orientacao = runCatching {
            ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching false
        val matrix = Matrix().apply {
            postRotate(exifDegrees(orientacao).toFloat())
            postRotate(degrees.toFloat())
        }
        val girada = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        FileOutputStream(file).use { girada.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        if (girada !== bitmap) girada.recycle()
        bitmap.recycle()
        true
    }.getOrDefault(false)

    private fun openInput(uri: Uri): InputStream? = when (val arquivo = localFile(uri)) {
        null -> context.contentResolver.openInputStream(uri)
        else -> arquivo.inputStream()
    }

    private fun openOutput(uri: Uri): OutputStream? = when (val arquivo = localFile(uri)) {
        // "wt": trunca o arquivo, senão sobra lixo no fim quando o novo é menor.
        null -> context.contentResolver.openOutputStream(uri, "wt")
        else -> FileOutputStream(arquivo)
    }

    /** Arquivo local (`file://` ou caminho absoluto); null para `content://`. */
    private fun localFile(uri: Uri): File? {
        val texto = uri.toString()
        return when {
            uri.scheme == ContentResolver.SCHEME_FILE -> uri.path?.let(::File)
            uri.scheme == ContentResolver.SCHEME_CONTENT -> null
            File(texto).isAbsolute -> File(texto) // caminho sem esquema (inclui "C:\..." nos testes)
            else -> null
        }
    }

    /** Grava [file] por cima do original; false sem permissão (o original fica intacto). */
    private fun writeBack(uri: Uri, file: File): Boolean = try {
        val output = openOutput(uri) ?: return false
        output.use { out -> file.inputStream().use { it.copyTo(out) } }
        true
    } catch (e: SecurityException) {
        false
    } catch (e: IOException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    } catch (e: UnsupportedOperationException) {
        false
    }

    private fun copyToAppStorage(file: File, origem: Uri): File? = runCatching {
        val pasta = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }
        val base = (localFile(origem)?.name ?: origem.lastPathSegment ?: "foto").substringAfterLast('/').substringAfterLast(':')
            .substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_").take(60).ifBlank { "foto" }
        val destino = File(pasta, "${base}_${System.currentTimeMillis()}.jpg")
        file.copyTo(destino, overwrite = true)
    }.getOrNull()

    private companion object {
        const val PHOTO_DIR = "fotos"
        const val JPEG_QUALITY = 95

        fun exifDegrees(orientation: Int): Int = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }
}
