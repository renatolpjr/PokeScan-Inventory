package br.com.pokescan.inventory.data.inventory.di

import br.com.pokescan.inventory.data.inventory.photos.AppStorageImportedPhotoStager
import br.com.pokescan.inventory.data.inventory.photos.DataStorePhotoOrganizationPreference
import br.com.pokescan.inventory.domain.inventory.photos.ImportedPhotoStager
import br.com.pokescan.inventory.data.inventory.photos.MediaStoreBatchPhotoStore
import br.com.pokescan.inventory.domain.inventory.photos.BatchPhotoStore
import br.com.pokescan.inventory.domain.inventory.photos.DefaultItemPhotoOrganizer
import br.com.pokescan.inventory.domain.inventory.photos.ItemPhotoOrganizer
import br.com.pokescan.inventory.domain.inventory.photos.PhotoOrganizationPreference
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Fotos reconhecidas em Imagens/PokeScan/<lote>/<SKU>.jpg. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PhotoOrganizationModule {

    @Binds
    @Singleton
    abstract fun bindItemPhotoOrganizer(impl: DefaultItemPhotoOrganizer): ItemPhotoOrganizer

    @Binds
    abstract fun bindBatchPhotoStore(impl: MediaStoreBatchPhotoStore): BatchPhotoStore

    @Binds
    abstract fun bindPhotoOrganizationPreference(impl: DataStorePhotoOrganizationPreference): PhotoOrganizationPreference

    @Binds
    abstract fun bindImportedPhotoStager(impl: AppStorageImportedPhotoStager): ImportedPhotoStager
}
