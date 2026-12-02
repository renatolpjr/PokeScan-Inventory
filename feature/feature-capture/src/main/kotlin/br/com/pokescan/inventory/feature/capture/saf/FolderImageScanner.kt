package br.com.pokescan.inventory.feature.capture.saf

object FolderImageScanner {
    private val supportedExtensions = setOf("jpg", "jpeg", "png", "webp", "heic")

    fun isSupportedImageFile(fileName: String?, isHidden: Boolean): Boolean {
        if (isHidden || fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return extension in supportedExtensions
    }

    fun sortByRelativePathDeterministic(paths: List<String>): List<String> {
        return paths.sortedWith(compareBy<String> { it.lowercase() }.thenBy { it })
    }
}
