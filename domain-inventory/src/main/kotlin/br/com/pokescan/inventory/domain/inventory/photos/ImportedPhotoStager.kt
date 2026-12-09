package br.com.pokescan.inventory.domain.inventory.photos

/**
 * Guarda no armazenamento do app uma cópia das fotos importadas da galeria. Os links do seletor
 * de fotos (`content://media/picker/...`) só valem enquanto o app está aberto: sem a cópia, a
 * foto da carta que vai para revisão não pôde mais ser levada para a pasta do lote.
 */
fun interface ImportedPhotoStager {
    /**
     * Devolve, na mesma ordem de [uris], a URI durável de cada foto. Se uma cópia falhar, mantém
     * a URI original naquela posição (a foto ainda é processada; só não será organizada depois).
     */
    suspend fun stage(batchId: String, uris: List<String>): List<String>

    companion object {
        val NONE = ImportedPhotoStager { _, uris -> uris }
    }
}
