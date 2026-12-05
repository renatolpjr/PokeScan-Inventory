package br.com.pokescan.inventory.data.inventory.photos

import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.inventory.photos.PhotoOrganizationPreference
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Lê a opção "Organizar fotos na pasta do lote" de Ajustes. */
class DataStorePhotoOrganizationPreference @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
) : PhotoOrganizationPreference {
    override suspend fun isEnabled(): Boolean = settingsDataStore.organizePhotosBySku.first()
}
