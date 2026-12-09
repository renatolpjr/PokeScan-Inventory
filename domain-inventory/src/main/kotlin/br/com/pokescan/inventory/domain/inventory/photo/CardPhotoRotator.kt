package br.com.pokescan.inventory.domain.inventory.photo

/**
 * Gira de verdade o arquivo da foto da carta (não só a visualização).
 *
 * A implementação grava o giro na orientação EXIF (sem recomprimir a imagem): quem lê a foto
 * (Coil, recorte do OpenCV) já respeita o EXIF, então a foto aparece e é reconhecida girada.
 */
interface CardPhotoRotator {
    /** Gira a foto em [uri] [degrees] graus no sentido horário (múltiplo de 90; negativo = anti-horário). */
    suspend fun rotate(uri: String, degrees: Int): PhotoRotationResult
}

sealed interface PhotoRotationResult {
    /** O próprio arquivo original foi alterado. */
    data class Saved(val uri: String) : PhotoRotationResult

    /**
     * Sem permissão de escrita no original (ex.: pasta escolhida só para leitura): a foto girada foi
     * gravada numa cópia no armazenamento do app, e o item deve passar a apontar para [uri].
     */
    data class SavedCopy(val uri: String) : PhotoRotationResult

    data class Failed(val reason: String) : PhotoRotationResult
}

/** Normaliza o giro para 0, 90, 180 ou 270. */
fun normalizeRotation(degrees: Int): Int = Math.floorMod(degrees, 360) / 90 * 90
