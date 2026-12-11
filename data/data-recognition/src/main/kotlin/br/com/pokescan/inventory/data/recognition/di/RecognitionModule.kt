package br.com.pokescan.inventory.data.recognition.di

import android.content.Context
import android.content.pm.ApplicationInfo
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.core.network.NetworkFactory
import br.com.pokescan.inventory.core.network.TcgdexApi
import br.com.pokescan.inventory.core.security.KeystoreCryptoManager
import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.core.security.SharedPreferencesSecureStorage
import br.com.pokescan.inventory.data.catalog.CatalogSyncManager
import br.com.pokescan.inventory.data.catalog.PrintedCodeResolver
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.data.recognition.RoomCandidateCatalog
import br.com.pokescan.inventory.data.recognition.TcgdexImageProvider
import br.com.pokescan.inventory.data.recognition.naming.AndroidLatinNames
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.domain.recognition.CandidateCatalog
import br.com.pokescan.inventory.domain.recognition.CandidateEmbeddingCache
import br.com.pokescan.inventory.data.recognition.RoomCandidateEmbeddingCache
import br.com.pokescan.inventory.domain.recognition.CandidateImageProvider
import br.com.pokescan.inventory.domain.recognition.CardRecognitionEngine
import br.com.pokescan.inventory.domain.recognition.DefaultCardRecognitionEngine
import br.com.pokescan.inventory.domain.recognition.RecognitionPrivacyPolicy
import br.com.pokescan.inventory.domain.recognition.VisionFallbackProvider
import br.com.pokescan.inventory.domain.recognition.VisualEmbedder
import br.com.pokescan.inventory.domain.recognition.CardPreprocessor
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.vision.embedding.MediaPipeVisualEmbedder
import br.com.pokescan.inventory.vision.fallback.DataStoreRecognitionPrivacyPolicy
import br.com.pokescan.inventory.vision.fallback.GeminiVisionFallbackProvider
import br.com.pokescan.inventory.vision.ocr.MlKitStructuredOcrExtractor
import br.com.pokescan.inventory.vision.opencv.OpenCvCardPreprocessor
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RecognitionBindsModule {

    @Binds
    @Singleton
    abstract fun bindCardPreprocessor(impl: OpenCvCardPreprocessor): CardPreprocessor

    @Binds
    @Singleton
    abstract fun bindOcrExtractor(impl: MlKitStructuredOcrExtractor): OcrExtractor

    @Binds
    @Singleton
    abstract fun bindCandidateCatalog(impl: RoomCandidateCatalog): CandidateCatalog

    @Binds
    @Singleton
    abstract fun bindManualCardLookup(impl: br.com.pokescan.inventory.data.recognition.RoomManualCardLookup): br.com.pokescan.inventory.domain.inventory.ManualCardLookup

    @Binds
    @Singleton
    abstract fun bindVisualEmbedder(impl: MediaPipeVisualEmbedder): VisualEmbedder

    @Binds
    @Singleton
    abstract fun bindCandidateEmbeddingCache(impl: RoomCandidateEmbeddingCache): CandidateEmbeddingCache

    @Binds
    @Singleton
    abstract fun bindCandidateImageProvider(impl: TcgdexImageProvider): CandidateImageProvider

    @Binds
    @Singleton
    abstract fun bindPrivacyPolicy(impl: DataStoreRecognitionPrivacyPolicy): RecognitionPrivacyPolicy

    @Binds
    @Singleton
    abstract fun bindFallbackProvider(impl: GeminiVisionFallbackProvider): VisionFallbackProvider

    @Binds
    @Singleton
    abstract fun bindCardRecognitionEngine(impl: DefaultCardRecognitionEngine): CardRecognitionEngine

    @Binds
    @Singleton
    abstract fun bindFooterRefiner(impl: br.com.pokescan.inventory.data.recognition.RoiFooterRefiner): br.com.pokescan.inventory.domain.recognition.FooterRefiner

    @Binds
    @Singleton
    abstract fun bindNameRegionReader(impl: br.com.pokescan.inventory.data.recognition.RoiNameReader): br.com.pokescan.inventory.domain.recognition.NameRegionReader
}

@Module
@InstallIn(SingletonComponent::class)
object RecognitionProvidesModule {

    @Provides
    @Singleton
    fun providePrintedCodeResolver(): PrintedCodeResolver = PrintedCodeResolver()

    @Provides
    @Singleton
    fun provideCatalogSyncManager(api: TcgdexApi, catalogDao: CatalogDao, latinNames: LatinNameResolver): CatalogSyncManager =
        CatalogSyncManager(api, catalogDao, latinName = { name -> latinNames.resolve(name)?.value })

    /** Nomes latinos das cartas japonesas/chinesas (dicionário `latin_names.tsv`, lido no 1º uso). */
    @Provides
    @Singleton
    fun provideLatinNameResolver(@ApplicationContext context: Context): LatinNameResolver =
        AndroidLatinNames.resolver(context)

    @Provides
    @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): SettingsDataStore =
        SettingsDataStore.fromContext(context)

    @Provides
    @Singleton
    fun provideSecretStore(@ApplicationContext context: Context): SecretStore =
        SecretStore(
            storage = SharedPreferencesSecureStorage(context),
            cryptoManager = KeystoreCryptoManager(),
        )

    @Provides
    @Singleton
    fun provideTcgdexClient(@ApplicationContext context: Context): OkHttpClient =
        NetworkFactory.createOkHttpClient(
            cacheDir = context.cacheDir,
            // Log HTTP só em builds debuggable (nunca em release).
            isDebug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )

    @Provides
    @Singleton
    fun provideTcgdexApi(client: OkHttpClient): TcgdexApi =
        NetworkFactory.createApi(baseUrl = "https://api.tcgdex.net/", client = client)
}
