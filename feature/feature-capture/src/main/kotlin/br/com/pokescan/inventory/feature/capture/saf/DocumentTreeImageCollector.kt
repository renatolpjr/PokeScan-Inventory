package br.com.pokescan.inventory.feature.capture.saf

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Varre recursivamente uma pasta escolhida via SAF.
 * Cada `listFiles`/`name`/`isDirectory` é uma chamada IPC ao provider, então tudo
 * roda em [Dispatchers.IO] e é cancelável.
 */
class DocumentTreeImageCollector @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Mantém acesso de leitura à pasta (o worker lê as imagens depois, em background).
     * Libera os grants mais antigos para não estourar o limite do sistema.
     */
    fun persistReadPermission(treeUri: Uri): Boolean {
        val resolver = context.contentResolver
        return try {
            val persisted = resolver.persistedUriPermissions
            if (persisted.size >= MAX_PERSISTED_GRANTS) {
                persisted.sortedBy { it.persistedTime }
                    .take(persisted.size - MAX_PERSISTED_GRANTS + 1)
                    .forEach { old ->
                        runCatching {
                            resolver.releasePersistableUriPermission(old.uri, old.flags())
                        }
                    }
            }
            // Escrita: girar a foto no Inventário grava o giro no próprio arquivo.
            try {
                resolver.takePersistableUriPermission(treeUri, READ_WRITE)
            } catch (e: SecurityException) {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            true
        } catch (e: SecurityException) {
            false
        }
    }

    suspend fun collect(treeUri: Uri, onProgress: (Int, Int) -> Unit): List<String> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val allFiles = mutableListOf<Pair<String, String>>()
        val stack = ArrayDeque<Pair<DocumentFile, String>>()
        stack.add(root to "")
        var visited = 0

        while (stack.isNotEmpty()) {
            ensureActive()
            val (node, prefix) = stack.removeLast()
            val children = node.listFiles().sortedBy { it.name.orEmpty().lowercase() }
            children.forEach { child ->
                val name = child.name.orEmpty()
                val path = if (prefix.isBlank()) name else "$prefix/$name"
                visited += 1
                onProgress(visited, visited + stack.size)
                if (child.isDirectory) {
                    stack.add(child to path)
                } else {
                    val hidden = name.startsWith('.')
                    if (FolderImageScanner.isSupportedImageFile(name, hidden)) {
                        allFiles.add(path to child.uri.toString())
                    }
                }
            }
        }

        allFiles
            .sortedWith(compareBy<Pair<String, String>> { it.first.lowercase() }.thenBy { it.first })
            .map { it.second }
    }

    private companion object {
        const val MAX_PERSISTED_GRANTS = 100
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun android.content.UriPermission.flags(): Int =
            (if (isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
    }
}
