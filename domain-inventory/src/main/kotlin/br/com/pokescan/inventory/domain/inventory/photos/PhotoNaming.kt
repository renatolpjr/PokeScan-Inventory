package br.com.pokescan.inventory.domain.inventory.photos

/**
 * Nomes das fotos organizadas na pasta do lote: `PokeScan/<lote>/<SKU>.jpg`, com `_2`, `_3`...
 * quando o mesmo SKU tem mais de uma foto (cartas repetidas somadas no estoque).
 * Regras puras, sem Android, para serem testadas na JVM.
 */
object PhotoNaming {
    const val ROOT_FOLDER = "PokeScan"
    const val DEFAULT_EXTENSION = "jpg"

    private const val MAX_BASE_LENGTH = 100
    private const val MAX_FOLDER_LENGTH = 60
    private const val FALLBACK_BASE = "CARTA"

    /** Só o que é seguro em qualquer sistema de arquivos (FAT do cartão SD, Windows via USB). */
    private val INVALID_FILE_CHARS = Regex("[^A-Za-z0-9._-]+")

    /** Proibidos no Windows/Android; acentos e espaços continuam (nome do lote é texto livre). */
    private val INVALID_FOLDER_CHARS = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]+")
    private val KNOWN_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")

    /** Nome do arquivo (sem extensão) a partir do SKU: `SV01-001-PT-NRM-NM`. */
    fun baseName(sku: String): String {
        val cleaned = sku.trim()
            .replace(INVALID_FILE_CHARS, "_")
            .trim('_', '.', '-')
            .take(MAX_BASE_LENGTH)
            .trimEnd('_', '.', '-')
        return cleaned.ifEmpty { FALLBACK_BASE }
    }

    /** Pasta do lote: o nome do lote sem caracteres proibidos (ou "Lote <id>" se vazio). */
    fun folderName(batchName: String?, batchId: String): String {
        val cleaned = batchName.orEmpty()
            .replace(INVALID_FOLDER_CHARS, "_")
            .trim()
            .trim('.', ' ')
            .take(MAX_FOLDER_LENGTH)
            .trim()
        return cleaned.ifEmpty { "Lote ${batchId.take(8)}" }
    }

    /** Extensão do arquivo atual em minúsculas; `jpg` quando desconhecida. */
    fun extension(fileName: String?): String {
        val ext = fileName?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase().orEmpty()
        return if (ext in KNOWN_EXTENSIONS) ext else DEFAULT_EXTENSION
    }

    /** `SKU.jpg` para a primeira foto, `SKU_2.jpg`, `SKU_3.jpg`... para as seguintes. */
    fun fileName(base: String, extension: String, index: Int): String =
        if (index <= 1) "$base.$extension" else "${base}_$index.$extension"

    /** O arquivo já tem o nome deste SKU (com ou sem sufixo numérico). */
    fun isNamedFor(fileName: String, base: String): Boolean =
        Regex("^${Regex.escape(base)}(_\\d+)?\\.[A-Za-z0-9]+$", RegexOption.IGNORE_CASE).matches(fileName)

    /**
     * Escolhe o nome final. [currentName] é o nome atual da foto **se ela já estiver na pasta
     * de destino**: se ele já corresponde ao SKU, fica como está (nada a renomear). Senão, o
     * primeiro nome livre entre [existingNames] (sem diferenciar maiúsculas, como no Windows).
     */
    fun chooseFileName(
        base: String,
        extension: String,
        existingNames: Collection<String>,
        currentName: String? = null,
    ): String {
        val taken = existingNames.mapTo(HashSet()) { it.lowercase() }
        var index = 1
        while (fileName(base, extension, index).lowercase() in taken) index++
        val firstFree = fileName(base, extension, index)
        if (currentName != null && isNamedFor(currentName, base)) {
            // Já tem o nome do SKU; só passa para "SKU.jpg" se ele estiver livre (sobrou de uma cópia apagada).
            return if (index == 1) firstFree else currentName
        }
        return firstFree
    }
}
