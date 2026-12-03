package br.com.pokescan.inventory.data.inventory.di

import br.com.pokescan.inventory.domain.inventory.AppendEntriesToBatchUseCase
import br.com.pokescan.inventory.domain.inventory.PhotoRequeuer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object PhotoRequeuerModule {

    /** Reprocessar = devolver a foto à fila do lote, que agenda o worker de reconhecimento. */
    @Provides
    fun providePhotoRequeuer(appendEntries: AppendEntriesToBatchUseCase): PhotoRequeuer =
        PhotoRequeuer { batchId, uris -> appendEntries.execute(batchId, uris) }
}
