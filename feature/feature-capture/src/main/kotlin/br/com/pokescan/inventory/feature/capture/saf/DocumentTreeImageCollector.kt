package br.com.pokescan.inventory.feature.capture.saf

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

class DocumentTreeImageCollector(
    private val context: Context,
) {
    fun collect(treeUri: Uri, onProgress: (Int, Int) -> Unit): List<String> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val allFiles = mutableListOf<Pair<String, String>>()
        val stack = ArrayDeque<Pair<DocumentFile, String>>()
        stack.add(root to "")
        var visited = 0

        while (stack.isNotEmpty()) {
            val (node, prefix) = stack.removeLast()
            val children = node.listFiles().sortedBy { it.name.orEmpty().lowercase() }
            children.forEach { child ->
                val path = if (prefix.isBlank()) child.name.orEmpty() else "$prefix/${child.name.orEmpty()}"
                visited += 1
                onProgress(visited, visited + stack.size)
                if (child.isDirectory) {
                    stack.add(child to path)
                } else {
                    val hidden = child.name?.startsWith('.') == true
                    if (FolderImageScanner.isSupportedImageFile(child.name, hidden)) {
                        allFiles.add(path to child.uri.toString())
                    }
                }
            }
        }

        return allFiles
            .sortedWith(compareBy<Pair<String, String>> { it.first.lowercase() }.thenBy { it.first })
            .map { it.second }
    }
}
