package br.com.pokescan.inventory.data.inventory.di

import br.com.pokescan.inventory.data.inventory.queue.RoomBatchQueueRepository
import br.com.pokescan.inventory.data.inventory.repository.DefaultSettingsRepository
import br.com.pokescan.inventory.data.inventory.repository.RoomInventoryRepository
import br.com.pokescan.inventory.data.inventory.repository.SecretStoreFallbackApiKeyRepository
import br.com.pokescan.inventory.data.inventory.repository.RoomCatalogRepository
import br.com.pokescan.inventory.domain.inventory.CatalogRepository
import br.com.pokescan.inventory.domain.inventory.FallbackApiKeyRepository
import br.com.pokescan.inventory.data.inventory.work.WorkManagerBatchScheduler
import br.com.pokescan.inventory.domain.inventory.BatchQueueRepository
import br.com.pokescan.inventory.domain.inventory.BatchWorkScheduler
import br.com.pokescan.inventory.data.recognition.EngineRecognitionStage
import br.com.pokescan.inventory.domain.inventory.InventoryRepository
import br.com.pokescan.inventory.domain.inventory.RecognitionStage
import br.com.pokescan.inventory.domain.inventory.SettingsRepository
import br.com.pokescan.inventory.data.inventory.logging.RoomAppLogRepository
import br.com.pokescan.inventory.domain.inventory.logging.AppLogRepository
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import br.com.pokescan.inventory.data.inventory.photo.ExifCardPhotoRotator
import br.com.pokescan.inventory.domain.inventory.photo.CardPhotoRotator
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class InventoryBindingsModule {

    @Binds
    @Singleton
    abstract fun bindInventoryRepository(impl: RoomInventoryRepository): InventoryRepository

    @Binds
    @Singleton
    abstract fun bindBatchQueueRepository(impl: RoomBatchQueueRepository): BatchQueueRepository

    @Binds
    @Singleton
    abstract fun bindBatchWorkScheduler(impl: WorkManagerBatchScheduler): BatchWorkScheduler


    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: DefaultSettingsRepository): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindFallbackApiKeyRepository(impl: SecretStoreFallbackApiKeyRepository): FallbackApiKeyRepository

    @Binds
    @Singleton
    abstract fun bindCatalogRepository(impl: RoomCatalogRepository): CatalogRepository

    @Binds
    @Singleton
    abstract fun bindRecognitionStage(impl: EngineRecognitionStage): RecognitionStage

    @Binds
    abstract fun bindAppLogRepository(impl: RoomAppLogRepository): AppLogRepository

    @Binds
    abstract fun bindAppLogger(impl: RoomAppLogRepository): AppLogger

    @Binds
    abstract fun bindCardPhotoRotator(impl: ExifCardPhotoRotator): CardPhotoRotator
}
