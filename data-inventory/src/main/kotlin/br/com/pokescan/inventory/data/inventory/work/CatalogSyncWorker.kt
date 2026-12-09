package br.com.pokescan.inventory.data.inventory.work

import br.com.pokescan.inventory.core.common.ApplicationScope
import kotlinx.coroutines.CoroutineDispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.Dispatcher
import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.data.catalog.CatalogSyncManager
import br.com.pokescan.inventory.data.inventory.catalog.PokeWalletCatalogSync
import br.com.pokescan.inventory.data.inventory.catalog.PokeWalletQuotaException
import br.com.pokescan.inventory.data.inventory.catalog.PokeWalletSyncResult
import br.com.pokescan.inventory.data.inventory.naming.LatinNameBackfill
import br.com.pokescan.inventory.data.inventory.repository.SkuBackfill
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.CatalogSource
import br.com.pokescan.inventory.domain.inventory.CatalogSources
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Baixa da TCGdex o catálogo (coleções + cartas) para o Room. Sem esse catálogo local o
 * reconhecimento não encontra candidatos e toda carta sai como "não identificada".
 *
 * Entrada opcional: [KEY_LANGUAGE] (só um idioma) e [KEY_SET_ID] (só uma coleção).
 * Sem entrada: todos os catálogos principais. Publica o progresso em [setProgress].
 */
@HiltWorker
class CatalogSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val catalogSyncManager: CatalogSyncManager,
    private val pokeWalletSync: PokeWalletCatalogSync,
    private val settingsDataStore: SettingsDataStore,
    private val scheduler: CatalogSyncScheduler,
    private val logger: AppLogger,
    private val latinNameBackfill: LatinNameBackfill,
) : CoroutineWorker(appContext, workerParams) {

    /** Sincroniza e, em seguida, completa os nomes latinos de cartas e itens (japonês/chinês). */
    override suspend fun doWork(): Result = sync().also { latinNameBackfill.runSafely() }

    private suspend fun sync(): Result {
        val language = inputData.getString(KEY_LANGUAGE)
        val setId = inputData.getString(KEY_SET_ID)

        if (language != null && setId != null && CatalogSources.isPokeWallet(setId)) {
            return syncPokeWalletSet(language, setId)
        }

        if (language != null && setId != null) {
            publish(language, setId, done = 0, total = 1, current = setId)
            return try {
                catalogSyncManager.syncSet(language, setId)
                publish(language, setId, done = 1, total = 1, current = null)
                logger.log(LogLevel.INFO, LogType.CATALOGO, "$language/$setId", "Coleção sincronizada")
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao sincronizar $language/$setId: ${e.javaClass.simpleName}")
                logger.log(LogLevel.ERRO, LogType.CATALOGO, "$language/$setId", "Falha ao sincronizar a coleção: ${e.javaClass.simpleName}", e.message)
                retryOrFail()
            }
        }

        var failures = 0
        for (lang in language?.let(::listOf) ?: CatalogLanguages.PRIMARY_CATALOGS) {
            if (sourceOf(lang) == CatalogSource.POKEWALLET) {
                if (!syncPokeWalletLanguage(lang)) failures += 1
                continue
            }
            try {
                val langFailures = catalogSyncManager.sync(lang) { done, total, current ->
                    publish(lang, null, done, total, current)
                }
                failures += langFailures
                logger.log(
                    if (langFailures == 0) LogLevel.INFO else LogLevel.AVISO,
                    LogType.CATALOGO,
                    "Catálogo $lang",
                    if (langFailures == 0) "Catálogo sincronizado" else "Catálogo sincronizado com $langFailures coleção(ões) com falha",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += 1
                Log.w(TAG, "Falha ao sincronizar catálogo '$lang': ${e.javaClass.simpleName}")
                logger.log(LogLevel.ERRO, LogType.CATALOGO, "Catálogo $lang", "Falha ao sincronizar: ${e.javaClass.simpleName}", e.message)
            }
        }
        return if (failures == 0) Result.success() else retryOrFail()
    }

    private suspend fun sourceOf(language: String): CatalogSource {
        val chosen = CatalogSource.fromName(settingsDataStore.catalogSource(language).first())
        return if (chosen == CatalogSource.POKEWALLET && CatalogSources.supportsPokeWallet(language)) chosen else CatalogSource.TCGDEX
    }

    /** Catálogo de um idioma pela PokéWallet. Devolve false se falhou (cota esgotada não é falha: agenda a retomada). */
    private suspend fun syncPokeWalletLanguage(lang: String): Boolean {
        val subject = "Catálogo $lang (PokéWallet)"
        return try {
            when (val result = pokeWalletSync.sync(lang) { done, total, current -> publish(lang, null, done, total, current) }) {
                is PokeWalletSyncResult.Done -> {
                    logger.log(
                        if (result.failures == 0) LogLevel.INFO else LogLevel.AVISO,
                        LogType.CATALOGO,
                        subject,
                        "Sincronizado: ${result.sets} coleção(ões) baixada(s), ${result.cards} cartas" +
                            if (result.failures > 0) ", ${result.failures} com falha" else "",
                    )
                    result.failures == 0
                }
                is PokeWalletSyncResult.Paused -> {
                    scheduler.resumePokeWallet(lang, null, result.resumeAt)
                    logger.log(
                        LogLevel.AVISO,
                        LogType.CATALOGO,
                        subject,
                        "Pausado em ${result.setsDone}/${result.setsTotal} coleções: ${result.reason}. Retoma às ${formatTime(result.resumeAt)}",
                    )
                    true
                }
                PokeWalletSyncResult.NotConfigured -> {
                    logger.log(LogLevel.ERRO, LogType.CATALOGO, subject, "Sem chave da PokéWallet: configure em Ajustes → Fontes de dados")
                    true
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha no catálogo PokéWallet '$lang': ${e.javaClass.simpleName}")
            logger.log(LogLevel.ERRO, LogType.CATALOGO, subject, "Falha ao sincronizar: ${e.javaClass.simpleName}", e.message)
            false
        }
    }

    private suspend fun syncPokeWalletSet(language: String, setId: String): Result {
        publish(language, setId, done = 0, total = 1, current = setId)
        val subject = "$language/$setId (PokéWallet)"
        return try {
            val cards = pokeWalletSync.syncSet(language, setId)
            publish(language, setId, done = 1, total = 1, current = null)
            logger.log(LogLevel.INFO, LogType.CATALOGO, subject, "Coleção sincronizada: $cards cartas")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: PokeWalletQuotaException) {
            scheduler.resumePokeWallet(language, setId, e.resumeAt)
            logger.log(LogLevel.AVISO, LogType.CATALOGO, subject, "Cota da PokéWallet esgotada. Retoma às ${formatTime(e.resumeAt)}", e.message)
            Result.success()
        } catch (e: Exception) {
            logger.log(LogLevel.ERRO, LogType.CATALOGO, subject, "Falha ao sincronizar a coleção: ${e.javaClass.simpleName}", e.message)
            retryOrFail()
        }
    }

    private fun formatTime(millis: Long): String =
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(millis))

    private fun retryOrFail(): Result =if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()

    private suspend fun publish(language: String, setId: String?, done: Int, total: Int, current: String?) {
        setProgress(
            workDataOf(
                KEY_LANGUAGE to language,
                KEY_SET_ID to setId,
                PROGRESS_DONE to done,
                PROGRESS_TOTAL to total,
                PROGRESS_CURRENT to current,
            ),
        )
    }

    companion object {
        private const val TAG = "CatalogSyncWorker"
        private const val MAX_ATTEMPTS = 3
        const val WORK_TAG = "catalog_sync"
        const val RESUME_TAG = "catalog_sync_resume"
        const val KEY_LANGUAGE = "language"
        const val KEY_SET_ID = "set_id"
        const val PROGRESS_DONE = "done"
        const val PROGRESS_TOTAL = "total"
        const val PROGRESS_CURRENT = "current"
    }
}

@Singleton
class CatalogSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val settingsDataStore: SettingsDataStore,
    @ApplicationScope private val scope: CoroutineScope,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val latinNameBackfill: LatinNameBackfill,
    private val skuBackfill: SkuBackfill,
) {
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresStorageNotLow(true)
        .build()

    /** Na abertura do app: baixa o catálogo se ainda estiver vazio e aplica a preferência semanal. */
    fun scheduleOnStartup() {
        scope.launch(ioDispatcher) {
            if (catalogDao.countCards() == 0) enqueue(ALL_WORK, workDataOf())
            applyAutoSync(settingsDataStore.catalogAutoSync.first())
            // Banco v6: nome latino do catálogo e dos itens salvos antes da atualização.
            latinNameBackfill.runSafely()
            // SKU de acordo com os dados da carta (revisadas antes da regra ficavam com o provisório).
            skuBackfill.runSafely()
        }
    }

    fun syncAll() = enqueue(ALL_WORK, workDataOf())

    fun syncLanguage(language: String) =
        enqueue("$LANGUAGE_WORK_PREFIX$language", workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language))

    fun syncSet(language: String, setId: String) = enqueue(
        "$SET_WORK_PREFIX$language:$setId",
        workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language, CatalogSyncWorker.KEY_SET_ID to setId),
    )

    /**
     * Retomada da sincronização pela PokéWallet quando a cota liberar ([resumeAt], epoch ms).
     * Substitui uma retomada já agendada para o mesmo idioma/coleção.
     */
    fun resumePokeWallet(language: String, setId: String?, resumeAt: Long) {
        val delayMs = (resumeAt - System.currentTimeMillis()).coerceAtLeast(MIN_RESUME_DELAY_MS) + RESUME_MARGIN_MS
        val input = if (setId == null) {
            workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language)
        } else {
            workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language, CatalogSyncWorker.KEY_SET_ID to setId)
        }
        workManager.enqueueUniqueWork(
            "$PW_RESUME_PREFIX$language:${setId.orEmpty()}",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setInputData(input)
                .setConstraints(constraints)
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .addTag(CatalogSyncWorker.WORK_TAG)
                .addTag(CatalogSyncWorker.RESUME_TAG)
                .build(),
        )
    }

    fun applyAutoSync(enabled: Boolean) {
        if (enabled) {
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CatalogSyncWorker>(7, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .setInitialDelay(7, TimeUnit.DAYS)
                    .addTag(CatalogSyncWorker.WORK_TAG)
                    .build(),
            )
        } else {
            workManager.cancelUniqueWork(PERIODIC_WORK)
        }
    }

    private fun enqueue(name: String, input: androidx.work.Data) {
        workManager.enqueueUniqueWork(
            name,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setInputData(input)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .addTag(CatalogSyncWorker.WORK_TAG)
                .build(),
        )
    }

    private companion object {
        const val ALL_WORK = "catalog_sync_all"
        const val LANGUAGE_WORK_PREFIX = "catalog_sync_lang:"
        const val SET_WORK_PREFIX = "catalog_sync_set:"
        const val PERIODIC_WORK = "catalog_sync_weekly"
        const val PW_RESUME_PREFIX = "catalog_sync_pw_resume:"
        const val MIN_RESUME_DELAY_MS = 60_000L
        const val RESUME_MARGIN_MS = 30_000L
    }
}
