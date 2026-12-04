package br.com.pokescan.inventory.data.inventory.carddata

import android.content.Context
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.CardDataDao
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.network.NetworkFactory
import br.com.pokescan.inventory.core.network.PokeWalletApi
import br.com.pokescan.inventory.core.network.TcgdexApi
import br.com.pokescan.inventory.core.security.KeystoreCryptoManager
import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.core.security.SharedPreferencesSecureStorage
import br.com.pokescan.inventory.data.inventory.catalog.PokeWalletCatalogSync
import br.com.pokescan.inventory.data.inventory.logging.HttpCallRecorder
import br.com.pokescan.inventory.domain.inventory.carddata.BackupQuotaGuard
import br.com.pokescan.inventory.domain.inventory.carddata.BackupStatus
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataBackupSettings
import br.com.pokescan.inventory.domain.inventory.carddata.CardDataRepository
import br.com.pokescan.inventory.domain.inventory.carddata.ResilientCardDataService
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton

/** TcgdexApi com timeout curto (4 s), para consultas interativas do fluxo resiliente. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class FastTcgdex

/**
 * Chave da PokéWallet: a colada em Ajustes (criptografada no [SecretStore]) tem prioridade;
 * senão a do `local.properties` (BuildConfig do core-network, para desenvolvimento).
 */
class PokeWalletKeyStore(private val secretStore: SecretStore) {
    @Volatile private var cached: String? = null
    @Volatile private var loaded = false

    fun current(): String? = userKey() ?: NetworkFactory.buildPokeWalletKey

    fun origin(): String? = when {
        userKey() != null -> "Ajustes"
        NetworkFactory.buildPokeWalletKey != null -> "local.properties"
        else -> null
    }

    private fun userKey(): String? {
        if (!loaded) {
            cached = runCatching { secretStore.read() }.getOrNull()?.takeIf { it.isNotBlank() }
            loaded = true
        }
        return cached
    }

    fun observeHasUserKey(): Flow<Boolean> = secretStore.observeHasKey()

    suspend fun save(key: String) = withContext(Dispatchers.IO) {
        secretStore.save(key.trim())
        cached = key.trim()
        loaded = true
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        secretStore.delete()
        cached = null
        loaded = true
    }
}

class DefaultCardDataBackupSettings(
    private val keys: PokeWalletKeyStore,
    private val dao: CardDataDao,
    private val guard: BackupQuotaGuard,
    private val clock: ClockProvider,
) : CardDataBackupSettings {

    override fun observeStatus(): Flow<BackupStatus> =
        // Recalcula quando a chave muda ou quando o limitador grava um novo estado.
        combine(keys.observeHasUserKey(), dao.observeQuota(RoomQuotaStateStore.POKEWALLET)) { _, _ -> Unit }
            .map {
                val q = guard.snapshot()
                BackupStatus(
                    configured = keys.current() != null,
                    keyOrigin = keys.origin(),
                    usedThisHour = q.hourCount,
                    hourlyLimit = guard.hourlyLimit,
                    usedToday = q.dayCount,
                    dailyLimit = guard.dailyLimit,
                    reportedRemainingHour = q.reportedRemainingHour,
                    reportedRemainingDay = q.reportedRemainingDay,
                    circuitOpenUntil = q.openUntil.takeIf { it > clock.now() },
                )
            }

    override suspend fun saveKey(key: String) {
        require(key.isNotBlank()) { "chave vazia" }
        keys.save(key)
    }

    override suspend fun clearKey() = keys.clear()
}

@Module
@InstallIn(SingletonComponent::class)
object CardDataModule {

    @Provides
    @Singleton
    @FastTcgdex
    fun provideFastTcgdexApi(client: OkHttpClient, recorder: HttpCallRecorder): TcgdexApi =
        NetworkFactory.createFastTcgdexApi(client, callLog = recorder.interceptor(HttpCallRecorder.TCGDEX))

    @Provides
    @Singleton
    fun providePokeWalletKeyStore(@ApplicationContext context: Context): PokeWalletKeyStore =
        PokeWalletKeyStore(
            SecretStore(
                storage = SharedPreferencesSecureStorage(context),
                cryptoManager = KeystoreCryptoManager(),
                secretKey = SecretStore.POKEWALLET_KEY,
            ),
        )

    @Provides
    @Singleton
    fun providePokeWalletApi(client: OkHttpClient, keys: PokeWalletKeyStore, recorder: HttpCallRecorder): PokeWalletApi =
        NetworkFactory.createPokeWalletApi(
            client,
            keyProvider = keys::current,
            callLog = recorder.interceptor(HttpCallRecorder.POKEWALLET),
        )

    /** Cliente para baixar imagens: põe a chave só nas URLs da PokéWallet. */
    @Provides
    @Singleton
    @Named("cardImages")
    fun provideImageClient(client: OkHttpClient, keys: PokeWalletKeyStore, guard: BackupQuotaGuard): OkHttpClient =
        client.newBuilder()
            .addInterceptor(PokeWalletImageQuotaInterceptor(guard))
            .addInterceptor(NetworkFactory.pokeWalletKeyInterceptor(keys::current))
            .build()

    @Provides
    @Singleton
    fun provideBackupQuotaGuard(dao: CardDataDao, clock: ClockProvider): BackupQuotaGuard =
        BackupQuotaGuard(store = RoomQuotaStateStore(dao), clock = clock)

    @Provides
    @Singleton
    fun provideCardDataRepository(
        dao: CardDataDao,
        catalogDao: CatalogDao,
        @FastTcgdex tcgdexApi: TcgdexApi,
        pokeWalletApi: PokeWalletApi,
        keys: PokeWalletKeyStore,
        guard: BackupQuotaGuard,
        logger: AppLogger,
        clock: ClockProvider,
    ): CardDataRepository = ResilientCardDataService(
        cache = RoomCardDataCache(dao, catalogDao),
        primary = TcgdexPrimaryCardSource(tcgdexApi, clock),
        backup = PokeWalletBackupCardSource(pokeWalletApi, keys::current, clock),
        guard = guard,
        clock = clock,
        logger = logger,
    )

    @Provides
    @Singleton
    fun providePokeWalletCatalogSync(
        api: PokeWalletApi,
        catalogDao: CatalogDao,
        guard: BackupQuotaGuard,
        keys: PokeWalletKeyStore,
        clock: ClockProvider,
        logger: AppLogger,
    ): PokeWalletCatalogSync = PokeWalletCatalogSync(
        api = api,
        catalogDao = catalogDao,
        guard = guard,
        isConfigured = { !keys.current().isNullOrBlank() },
        clock = clock,
        logger = logger,
    )

    @Provides
    @Singleton
    fun provideBackupSettings(
        keys: PokeWalletKeyStore,
        dao: CardDataDao,
        guard: BackupQuotaGuard,
        clock: ClockProvider,
    ): CardDataBackupSettings = DefaultCardDataBackupSettings(keys, dao, guard, clock)
}
