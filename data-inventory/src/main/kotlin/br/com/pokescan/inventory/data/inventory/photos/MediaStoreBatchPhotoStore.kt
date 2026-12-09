package br.com.pokescan.inventory.data.inventory.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.RequiresApi
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.domain.inventory.photos.BatchPhotoStore
import br.com.pokescan.inventory.domain.inventory.photos.PhotoNaming
import br.com.pokescan.inventory.domain.inventory.photos.PhotoPlacement
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fotos organizadas em **Imagens/PokeScan/<lote>/<SKU>.jpg**, visíveis na galeria e no PC via USB.
 *
 * - Android 10+: MediaStore com `RELATIVE_PATH`, sem permissão de armazenamento. A foto da câmera
 *   (arquivo interno `scans/<lote>`) é copiada para lá e o arquivo interno apagado (= movida); as
 *   importadas da galeria/pasta são copiadas e o original fica intacto (o Android não deixa o app
 *   apagar foto alheia sem confirmação). Depois disso a entrada é do app: renomear ou trocar de
 *   pasta é só um `update`, e a URI `content://` continua a mesma.
 * - Android 8 e 9: `Android/data/<pacote>/files/Pictures/PokeScan` ([FilePhotoMover]).
 */
@Singleton
class MediaStoreBatchPhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : BatchPhotoStore {

    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun place(placement: PhotoPlacement): String? = withContext(ioDispatcher) {
        try {
            val source = Uri.parse(placement.sourceUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                placeInMediaStore(source, placement)
            } else {
                placeInAppPictures(source, placement)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao organizar a foto: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun placeInMediaStore(source: Uri, placement: PhotoPlacement): String? {
        val relativePath = "${Environment.DIRECTORY_PICTURES}/${PhotoNaming.ROOT_FOLDER}/${placement.folderName}/"
        val owned = ownedMediaEntry(source)
        val extension = PhotoNaming.extension(owned?.displayName ?: displayNameOf(source))
        val current = owned?.takeIf { samePath(it.relativePath, relativePath) }?.displayName
        val existing = namesIn(relativePath, excludeId = owned?.id)
        val target = PhotoNaming.chooseFileName(placement.baseName, extension, existing, current)

        if (owned != null) {
            if (current == target) return source.toString()
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, target)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            }
            return if (resolver.update(source, values, null, null) > 0) source.toString() else null
        }

        // Abre a origem antes de criar a entrada: link do seletor de fotos que perdeu a permissão
        // (importações antigas) não pode deixar uma pasta vazia em Imagens/PokeScan.
        val input = runCatching { resolver.openInputStream(source) }.getOrNull() ?: return null
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, target)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType(extension))
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val created = input.use { stream ->
            val entry = resolver.insert(collection, values) ?: return null
            val copied = runCatching {
                resolver.openOutputStream(entry)?.use { output -> stream.copyTo(output) } != null
            }.getOrDefault(false)
            if (copied) entry else {
                resolver.delete(entry, null, null)
                return null
            }
        }
        resolver.update(created, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        deleteIfPrivateScan(source)
        return created.toString()
    }

    override suspend fun deleteUnreferenced(referencedUris: Set<String>): Int = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext 0
        try {
            deleteOrphansInMediaStore(referencedUris)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao limpar cópias repetidas: ${e.javaClass.simpleName}")
            0
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun deleteOrphansInMediaStore(referenced: Set<String>): Int {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.OWNER_PACKAGE_NAME)
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        val prefix = "${Environment.DIRECTORY_PICTURES}/${PhotoNaming.ROOT_FOLDER}/%"
        val orphans = mutableListOf<Uri>()
        resolver.query(collection, projection, selection, arrayOf(prefix), null)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) != context.packageName) continue
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                if (uri.toString() !in referenced) orphans += uri
            }
        }
        return orphans.count { resolver.delete(it, null, null) > 0 }
    }

    private fun placeInAppPictures(source: Uri, placement: PhotoPlacement): String? {
        val pictures = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: File(context.filesDir, Environment.DIRECTORY_PICTURES)
        val mover = FilePhotoMover(
            targetRoot = File(pictures, PhotoNaming.ROOT_FOLDER),
            appDirs = listOfNotNull(context.filesDir, context.getExternalFilesDir(null)),
        )
        val sourceFile = if (source.scheme == ContentResolver.SCHEME_FILE) source.path?.let(::File) else null
        val placed = mover.place(
            sourceFile = sourceFile,
            sourceDisplayName = if (sourceFile == null) displayNameOf(source) else null,
            folderName = placement.folderName,
            baseName = placement.baseName,
            openSource = { resolver.openInputStream(source) },
        ) ?: return null
        return Uri.fromFile(placed).toString()
    }

    private data class OwnedEntry(val id: Long, val displayName: String, val relativePath: String)

    /** Entrada do MediaStore criada por este app (já organizada antes). null para o resto. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun ownedMediaEntry(uri: Uri): OwnedEntry? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority != MediaStore.AUTHORITY) return null
        if (uri.pathSegments.contains("picker")) return null
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.OWNER_PACKAGE_NAME,
        )
        return runCatching {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val owner = cursor.getString(3)
                if (owner != context.packageName) return@use null
                OwnedEntry(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getString(2).orEmpty())
            }
        }.getOrNull()
    }

    /** Nomes já usados na pasta (o app só enxerga as próprias fotos, o que basta para o SKU). */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun namesIn(relativePath: String, excludeId: Long?): List<String> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} = ?"
        val names = mutableListOf<String>()
        resolver.query(collection, projection, selection, arrayOf(relativePath), null)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getLong(0) == excludeId) continue
                cursor.getString(1)?.let(names::add)
            }
        }
        return names
    }

    private fun displayNameOf(uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    /** A foto da câmera fica em `filesDir/scans/<lote>`: depois de copiada, sai de lá (= mover). */
    private fun deleteIfPrivateScan(source: Uri) {
        if (source.scheme != ContentResolver.SCHEME_FILE) return
        val file = source.path?.let(::File) ?: return
        val scans = File(context.filesDir, SCANS_DIR).canonicalPath + File.separator
        if (file.canonicalPath.startsWith(scans)) file.delete()
    }

    private fun samePath(a: String, b: String) = a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true)

    private fun mimeType(extension: String): String = when (extension) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic", "heif" -> "image/heif"
        else -> "image/jpeg"
    }

    private companion object {
        const val TAG = "PokeScanPhotos"
        const val SCANS_DIR = "scans"
    }
}
