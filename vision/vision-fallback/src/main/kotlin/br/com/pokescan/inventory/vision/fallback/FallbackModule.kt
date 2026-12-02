package br.com.pokescan.inventory.vision.fallback

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FallbackModule {

    @Binds
    @Singleton
    abstract fun bindGeminiTransport(impl: OkHttpGeminiTransport): GeminiHttpTransport

    @Binds
    @Singleton
    abstract fun bindGeminiApiKeyProvider(impl: SecretStoreGeminiApiKeyProvider): GeminiApiKeyProvider
}
