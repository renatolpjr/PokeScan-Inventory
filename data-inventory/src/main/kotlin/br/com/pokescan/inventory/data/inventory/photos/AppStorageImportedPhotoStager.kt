package br.com.pokescan.inventory.data.inventory.photos

import android.content.Context
import android.net.Uri
import android.util.Log
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.inventory.photos.ImportedPhotoStager
import br.com.pokescan.inventory.domain.inventory.photos.PhotoNaming
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * Copia a foto importada para `filesDir/scans/<lote>` (a mesma pasta da câmera). Depois disso ela
 * é tratada como foto do app: organizada e então removida de `scans`; o original do usuário
 * nunca é tocado.
 */
class AppStorageImportedPhotoStager @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : ImportedPhotoStager {

    override suspend fun stage(batchId: String, uris: List<String>): List<String> = withContext(ioDispatcher) {
        val dir = File(context.filesDir, "scans/$batchId")
        uris.map { uri ->
            ensureActive()
            copyOne(dir, uri) ?: uri
        }
    }

    private fun copyOne(dir: File, uri: String): String? {
        val source = Uri.parse(uri)
        val target = File(dir, "import-${UUID.randomUUID()}.${extensionOf(source)}")
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return null
            val copied = context.contentResolver.openInputStream(source)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            if (copied == null) null else Uri.fromFile(target).toString()
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: Exception) {
            target.delete()
            Log.w(TAG, "Foto importada não copiada: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun extensionOf(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return PhotoNaming.extension(name ?: uri.lastPathSegment)
    }

    private companion object {
        const val TAG = "PokeScanPhotos"
    }
}
