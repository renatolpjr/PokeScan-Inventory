package br.com.pokescan.inventory.data.inventory.repository

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import br.com.pokescan.inventory.core.database.dao.CatalogDao
import br.com.pokescan.inventory.core.database.entity.CatalogSetWithCardCount
import br.com.pokescan.inventory.core.datastore.SettingsDataStore
import br.com.pokescan.inventory.data.catalog.CatalogSyncManager
import br.com.pokescan.inventory.data.inventory.work.CatalogSyncScheduler
import br.com.pokescan.inventory.data.inventory.work.CatalogSyncWorker
import br.com.pokescan.inventory.domain.inventory.CatalogCardInfo
import br.com.pokescan.inventory.domain.inventory.CatalogRepository
import br.com.pokescan.inventory.domain.inventory.CatalogSource
import br.com.pokescan.inventory.domain.inventory.CatalogSetInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSyncState
import br.com.pokescan.inventory.domain.inventory.CatalogSyncStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomCatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val settingsDataStore: SettingsDataStore,
    private val scheduler: CatalogSyncScheduler,
) : CatalogRepository {

    override fun observeSets(language: String): Flow<List<CatalogSetInfo>> =
        catalogDao.observeSetsWithCardCount(language).map { sets -> sets.map { it.toInfo() } }

    override fun observeSet(language: String, setId: String): Flow<CatalogSetInfo?> =
        catalogDao.observeSetWithCardCount(setId, language).map { it?.toInfo() }

    override fun observeCards(language: String, setId: String): Flow<List<CatalogCardInfo>> =
        catalogDao.observeCardsBySet(setId, language).map { cards ->
            cards.map {
                CatalogCardInfo(
                    id = it.id,
                    localId = it.localId,
                    name = it.latinName?.takeIf(String::isNotBlank) ?: it.name,
                    imageBaseUrl = it.imageBase,
                    originalName = it.name.takeIf { _ -> !it.latinName.isNullOrBlank() },
                )
            }
        }

    override fun observeSyncStatus(): Flow<CatalogSyncStatus> =
        WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(CatalogSyncWorker.WORK_TAG)
            .map(::toStatus)

    override fun observeAutoSyncEnabled(): Flow<Boolean> = settingsDataStore.catalogAutoSync

    override suspend fun setAutoSyncEnabled(enabled: Boolean) {
        settingsDataStore.setCatalogAutoSync(enabled)
        scheduler.applyAutoSync(enabled)
    }

    override fun syncAll() = scheduler.syncAll()
    override fun syncLanguage(language: String) = scheduler.syncLanguage(language)
    override fun syncSet(language: String, setId: String) = scheduler.syncSet(language, setId)

    override fun observeSource(language: String): Flow<CatalogSource> =
        settingsDataStore.catalogSource(language).map(CatalogSource::fromName)

    override suspend fun setSource(language: String, source: CatalogSource) =
        settingsDataStore.setCatalogSource(language, source.name)

    /** A execução em andamento tem prioridade; o trabalho semanal agendado não conta como ativo. */
    private fun toStatus(infos: List<WorkInfo>): CatalogSyncStatus {
        val oneTime = infos.filter { it.periodicityInfo == null }
        val running = oneTime.firstOrNull { it.state == WorkInfo.State.RUNNING }
        if (running != null) {
            val progress = running.progress
            return CatalogSyncStatus(
                state = CatalogSyncState.RUNNING,
                language = progress.getString(CatalogSyncWorker.KEY_LANGUAGE),
                setId = progress.getString(CatalogSyncWorker.KEY_SET_ID),
                done = progress.getInt(CatalogSyncWorker.PROGRESS_DONE, 0),
                total = progress.getInt(CatalogSyncWorker.PROGRESS_TOTAL, 0),
                currentSetName = progress.getString(CatalogSyncWorker.PROGRESS_CURRENT),
            )
        }
        val pending = oneTime.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        val waiting = pending.firstOrNull { CatalogSyncWorker.RESUME_TAG !in it.tags }
        val quotaResume = pending.firstOrNull { CatalogSyncWorker.RESUME_TAG in it.tags }
        if (waiting == null && quotaResume != null) {
            return CatalogSyncStatus(
                state = CatalogSyncState.WAITING_QUOTA,
                language = quotaResume.progress.getString(CatalogSyncWorker.KEY_LANGUAGE),
                resumeAt = quotaResume.nextScheduleTimeMillis.takeIf { it in 1 until Long.MAX_VALUE },
            )
        }
        if (waiting != null) {
            return CatalogSyncStatus(
                state = if (waiting.runAttemptCount > 0) CatalogSyncState.WAITING_RETRY else CatalogSyncState.QUEUED,
            )
        }
        // WorkInfo não informa quando terminou: só acusa falha se nenhuma execução recente deu certo.
        val failed = oneTime.any { it.state == WorkInfo.State.FAILED } &&
            oneTime.none { it.state == WorkInfo.State.SUCCEEDED }
        return CatalogSyncStatus(state = if (failed) CatalogSyncState.FAILED else CatalogSyncState.IDLE)
    }

    private fun CatalogSetWithCardCount.toInfo() = CatalogSetInfo(
        id = set.id,
        language = set.lang,
        name = set.name,
        printedCode = set.printedCode,
        printedTotal = set.printedTotal,
        total = set.total,
        syncedCards = syncedCards,
        lastSyncedAt = set.syncedAt.takeIf { it != CatalogSyncManager.NEVER_SYNCED },
        releaseDate = set.releaseDate,
        logoUrl = set.logoUrl,
        symbolUrl = set.symbolUrl,
    )
}
