package br.com.pokescan.inventory.domain.inventory.photo

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import javax.inject.Inject

/**
 * Gira a foto de um item do inventário e grava no arquivo. Se o original não aceitar escrita, a
 * foto girada vira uma cópia no armazenamento do app e o item passa a apontar para ela.
 */
class RotateItemPhotoUseCase @Inject constructor(
    private val rotator: CardPhotoRotator,
    private val repository: InventoryRepository,
    private val clockProvider: ClockProvider,
) {
    suspend fun execute(itemId: String, degrees: Int): PhotoRotationResult {
        val item = repository.getItemById(itemId)
            ?: return PhotoRotationResult.Failed("Carta não encontrada.")
        val foto = item.localPhotoUri?.takeIf { it.isNotBlank() }
            ?: return PhotoRotationResult.Failed("Esta carta não tem foto para girar.")
        val resultado = rotator.rotate(foto, degrees)
        if (resultado is PhotoRotationResult.SavedCopy) {
            repository.updateItem(item.copy(localPhotoUri = resultado.uri, updatedAt = clockProvider.now()))
        }
        return resultado
    }
}
