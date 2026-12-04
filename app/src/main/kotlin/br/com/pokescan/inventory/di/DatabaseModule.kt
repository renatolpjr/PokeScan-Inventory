package br.com.pokescan.inventory.di

import android.content.Context
import androidx.room.Room
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.common.SystemClockProvider
import br.com.pokescan.inventory.core.database.PokeScanDatabase
import br.com.pokescan.inventory.core.database.dao.AppLogDao
import br.com.pokescan.inventory.core.database.dao.BatchDao
import br.com.pokescan.inventory.core.database.dao.CardDataDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.dao.PrintedCodeMapDao
import br.com.pokescan.inventory.core.database.dao.RecognitionCandidateDao
import br.com.pokescan.inventory.core.database.dao.ScanQueueDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.database.dao.VisionEmbeddingDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PokeScanDatabase {
        return Room.databaseBuilder(
            context,
            PokeScanDatabase::class.java,
            "pokescan.db",
        )
            .addCallback(PokeScanDatabase.SeedPrintedCodesCallback(context))
            .addMigrations(
                PokeScanDatabase.MIGRATION_1_2,
                PokeScanDatabase.MIGRATION_2_3,
                PokeScanDatabase.MIGRATION_3_4,
                PokeScanDatabase.MIGRATION_4_5,
            )
            .build()
    }

    @Provides fun provideBatchDao(db: PokeScanDatabase): BatchDao = db.batchDao()
    @Provides fun provideScannedCardItemDao(db: PokeScanDatabase): ScannedCardItemDao = db.scannedCardItemDao()
    @Provides fun provideCatalogDao(db: PokeScanDatabase): CatalogDao = db.catalogDao()
    @Provides fun providePrintedCodeMapDao(db: PokeScanDatabase): PrintedCodeMapDao = db.printedCodeMapDao()
    @Provides fun provideRecognitionCandidateDao(db: PokeScanDatabase): RecognitionCandidateDao = db.recognitionCandidateDao()
    @Provides fun provideVisionEmbeddingDao(db: PokeScanDatabase): VisionEmbeddingDao = db.visionEmbeddingDao()
    @Provides fun provideScanQueueDao(db: PokeScanDatabase): ScanQueueDao = db.scanQueueDao()
    @Provides fun provideMarketPriceDao(db: PokeScanDatabase): MarketPriceDao = db.marketPriceDao()
    @Provides fun provideAppLogDao(db: PokeScanDatabase): AppLogDao = db.appLogDao()
    @Provides fun provideCardDataDao(db: PokeScanDatabase): CardDataDao = db.cardDataDao()

    @Provides
    @Singleton
    fun provideClockProvider(): ClockProvider = SystemClockProvider
}
