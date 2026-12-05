package br.com.pokescan.inventory.domain.inventory.photos

import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Opção de Ajustes "Organizar fotos na pasta do lote" e o botão "Organizar agora". */
class ManagePhotoOrganizationUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val organizer: ItemPhotoOrganizer,
) {
    fun observeEnabled(): Flow<Boolean> = settingsRepository.observeOrganizePhotosBySku()

    /** Liga/desliga. Ao ligar, organiza já as fotos das cartas reconhecidas; devolve quantas mudaram. */
    suspend fun setEnabled(enabled: Boolean): Int {
        settingsRepository.setOrganizePhotosBySku(enabled)
        return if (enabled) organizer.organizeAll() else 0
    }

    /** Organiza as fotos de todas as cartas reconhecidas; devolve quantas mudaram de lugar/nome. */
    suspend fun organizeNow(): Int = organizer.organizeAll()
}
