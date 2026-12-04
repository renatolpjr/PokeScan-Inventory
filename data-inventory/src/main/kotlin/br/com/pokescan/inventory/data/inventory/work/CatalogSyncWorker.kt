package br.com.pokescan.inventory.data.inventory.work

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
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.logging.AppLogger
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    private val logger: AppLogger,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val language = inputData.getString(KEY_LANGUAGE)
        val setId = inputData.getString(KEY_SET_ID)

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

    private fun retryOrFail(): Result = if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()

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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresStorageNotLow(true)
        .build()

    /** Na abertura do app: baixa o catálogo se ainda estiver vazio e aplica a preferência semanal. */
    fun scheduleOnStartup() {
        scope.launch {
            if (catalogDao.countCards() == 0) enqueue(ALL_WORK, workDataOf())
            applyAutoSync(settingsDataStore.catalogAutoSync.first())
        }
    }

    fun syncAll() = enqueue(ALL_WORK, workDataOf())

    fun syncLanguage(language: String) =
        enqueue("$LANGUAGE_WORK_PREFIX$language", workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language))

    fun syncSet(language: String, setId: String) = enqueue(
        "$SET_WORK_PREFIX$language:$setId",
        workDataOf(CatalogSyncWorker.KEY_LANGUAGE to language, CatalogSyncWorker.KEY_SET_ID to setId),
    )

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
    }
}
