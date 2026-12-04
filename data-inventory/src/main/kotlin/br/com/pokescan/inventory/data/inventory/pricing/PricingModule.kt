package br.com.pokescan.inventory.data.inventory.pricing

import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import kotlinx.coroutines.CoroutineDispatcher
import android.content.Context
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.dao.MarketPriceDao
import br.com.pokescan.inventory.core.database.dao.ScannedCardItemDao
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.core.network.MypCardsApi
import br.com.pokescan.inventory.core.network.NetworkFactory
import br.com.pokescan.inventory.core.security.KeystoreCryptoManager
import br.com.pokescan.inventory.data.inventory.logging.HttpCallRecorder
import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.core.security.SharedPreferencesSecureStorage
import br.com.pokescan.inventory.domain.inventory.pricing.MarketPriceRepository
import br.com.pokescan.inventory.domain.inventory.pricing.MypCardsTokenRepository
import br.com.pokescan.inventory.domain.inventory.pricing.PriceUpdateScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Singleton

/** Token do MYP Cards guardado criptografado (mesmo esquema da chave do Gemini). */
class SecretStoreMypCardsTokenRepository(private val secretStore: SecretStore) : MypCardsTokenRepository {
    @Volatile private var cached: String? = null
    @Volatile private var loaded = false

    fun current(): String? {
        if (!loaded) {
            cached = runCatching { secretStore.read() }.getOrNull()
            loaded = true
        }
        return cached
    }

    override fun observeHasToken(): Flow<Boolean> = secretStore.observeHasKey()

    override suspend fun save(token: String) = withContext(Dispatchers.IO) {
        secretStore.save(token.trim())
        cached = token.trim()
        loaded = true
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        secretStore.delete()
        cached = null
        loaded = true
    }
}

@Module
@InstallIn(SingletonComponent::class)
object PricingModule {

    @Provides
    @Singleton
    fun provideMypTokenRepository(@ApplicationContext context: Context): SecretStoreMypCardsTokenRepository =
        SecretStoreMypCardsTokenRepository(
            SecretStore(
                storage = SharedPreferencesSecureStorage(context),
                cryptoManager = KeystoreCryptoManager(),
                secretKey = SecretStore.MYP_CARDS_TOKEN_KEY,
            ),
        )

    @Provides
    fun bindMypTokenRepository(impl: SecretStoreMypCardsTokenRepository): MypCardsTokenRepository = impl

    @Provides
    @Singleton
    fun provideMypCardsApi(
        client: OkHttpClient,
        tokens: SecretStoreMypCardsTokenRepository,
        recorder: HttpCallRecorder,
    ): MypCardsApi = NetworkFactory.createMypCardsApi(
        client,
        tokenProvider = tokens::current,
        callLog = recorder.interceptor(HttpCallRecorder.MYP),
    )

    @Provides
    @Singleton
    fun provideMarketPriceRepository(
        @ApplicationContext context: Context,
        dao: MarketPriceDao,
        catalogDao: CatalogDao,
        itemDao: ScannedCardItemDao,
        api: MypCardsApi,
        cardDataRepository: CardDataRepository,
        settingsDataStore: SettingsDataStore,
        logger: AppLogger,
        tokens: SecretStoreMypCardsTokenRepository,
        clock: ClockProvider,
        @Dispatcher(PokeScanDispatchers.IO) ioDispatcher: CoroutineDispatcher,
        latinNames: LatinNameResolver,
    ): DefaultMarketPriceRepository = DefaultMarketPriceRepository(
        context = context,
        dao = dao,
        catalogDao = catalogDao,
        itemDao = itemDao,
        gateway = RetrofitMypCardsGateway(api, MypRateLimiter(hasToken = { tokens.current() != null })),
        cardDataRepository = cardDataRepository,
        settingsDataStore = settingsDataStore,
        logger = logger,
        clock = clock,
        ioDispatcher = ioDispatcher,
        latinNames = latinNames,
    )

    @Provides
    fun bindMarketPriceRepository(impl: DefaultMarketPriceRepository): MarketPriceRepository = impl

    @Provides
    fun bindPriceUpdateScheduler(impl: WorkManagerPriceUpdateScheduler): PriceUpdateScheduler = impl
}
