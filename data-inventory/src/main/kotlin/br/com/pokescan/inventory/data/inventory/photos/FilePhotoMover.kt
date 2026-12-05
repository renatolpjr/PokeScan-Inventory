package br.com.pokescan.inventory.data.inventory.photos

import br.com.pokescan.inventory.domain.inventory.photos.PhotoNaming
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Organização com arquivos comuns (`java.io.File`): usada no Android 8 e 9, que não têm
 * `RELATIVE_PATH` no MediaStore, e testável na JVM. [targetRoot] é a pasta `PokeScan`;
 * [appDirs] são as pastas do app cujos arquivos podem ser movidos (os demais são copiados).
 */
class FilePhotoMover(
    private val targetRoot: File,
    private val appDirs: List<File>,
) {
    /**
     * Leva a foto para `targetRoot/<folder>/<base>[_N].<ext>`. [sourceFile] é o arquivo de origem
     * quando a URI é `file://`; senão [openSource] abre o conteúdo (galeria, pasta via SAF) para
     * copiar. Devolve o arquivo final ou null se não conseguiu.
     */
    fun place(
        sourceFile: File?,
        sourceDisplayName: String?,
        folderName: String,
        baseName: String,
        openSource: () -> InputStream?,
    ): File? {
        val owned = sourceFile?.takeIf { it.isFile && isAppFile(it) }
        // Foto importada sem leitura (link que perdeu a permissão): nada a fazer, nem pasta vazia.
        val importedInput = if (owned == null) (runCatching(openSource).getOrNull() ?: return null) else null
        val dir = File(targetRoot, folderName)
        if (!dir.isDirectory && !dir.mkdirs()) {
            importedInput?.close()
            return null
        }
        val extension = PhotoNaming.extension(owned?.name ?: sourceDisplayName ?: sourceFile?.name)
        val current = owned?.takeIf { it.parentFile?.canonicalPath == dir.canonicalPath }?.name
        val existing = dir.list()?.filter { it != current }.orEmpty()
        val target = File(dir, PhotoNaming.chooseFileName(baseName, extension, existing, current))

        if (owned != null) {
            if (owned.canonicalPath == target.canonicalPath) return target
            if (owned.renameTo(target)) return target
        }
        // Cópia (fotos importadas ou rename entre volumes diferentes).
        return try {
            val input = importedInput ?: owned!!.inputStream()
            input.use { stream -> target.outputStream().use { stream.copyTo(it) } }
            // Só apaga o original quando é do próprio app (foto da câmera): o resto é do usuário.
            owned?.delete()
            target
        } catch (e: IOException) {
            target.delete()
            null
        }
    }

    private fun isAppFile(file: File): Boolean {
        val path = file.canonicalPath
        return appDirs.any { dir -> path.startsWith(dir.canonicalPath + File.separator) }
    }
}
