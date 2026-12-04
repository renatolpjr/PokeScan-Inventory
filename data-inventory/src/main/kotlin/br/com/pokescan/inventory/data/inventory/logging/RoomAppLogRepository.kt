package br.com.pokescan.inventory.data.inventory.logging

import kotlinx.coroutines.CoroutineDispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.Dispatcher
import android.util.Log
import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.AppLogDao
import br.com.pokescan.inventory.core.database.entity.AppLogEntity
import br.com.pokescan.inventory.domain.inventory.logging.AppLogEntry
import br.com.pokescan.inventory.domain.inventory.logging.AppLogFilter
import br.com.pokescan.inventory.domain.inventory.logging.AppLogRepository
import br.com.pokescan.inventory.domain.inventory.logging.LogLevel
import br.com.pokescan.inventory.domain.inventory.logging.LogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Registros em Room, com limpeza automática (30 dias / 5.000 registros). */
@Singleton
class RoomAppLogRepository @Inject constructor(
    private val dao: AppLogDao,
    private val clock: ClockProvider,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : AppLogRepository {

    private val inserts = AtomicInteger(0)

    override suspend fun log(
        level: LogLevel,
        type: LogType,
        title: String,
        message: String,
        detail: String?,
        tcgdexId: String?,
    ) {
        try {
            withContext(ioDispatcher) {
                dao.insert(
                    AppLogEntity(
                        timestamp = clock.now(),
                        level = level.name,
                        type = type.name,
                        title = title.take(MAX_TITLE),
                        message = message.take(MAX_MESSAGE),
                        detail = detail?.take(MAX_DETAIL),
                        tcgdexId = tcgdexId,
                    ),
                )
                if (inserts.incrementAndGet() % PRUNE_EVERY == 0) {
                    dao.deleteOlderThan(clock.now() - RETENTION_MS)
                    dao.trimTo(MAX_ROWS)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao gravar registro: ${e.javaClass.simpleName}")
        }
    }

    override fun observe(filter: AppLogFilter): Flow<List<AppLogEntry>> =
        dao.observe(
            from = filter.from,
            to = filter.to,
            type = filter.type?.name,
            level = filter.level?.name,
            query = filter.query.trim().takeIf { it.isNotEmpty() },
            limit = filter.limit,
        ).map { rows -> rows.map { it.toDomain() } }

    override fun observeCountByType(): Flow<Map<LogType, Int>> =
        dao.observeCountByType().map { rows ->
            rows.mapNotNull { row -> parseType(row.type)?.let { it to row.total } }.toMap()
        }

    override suspend fun clear() = withContext(ioDispatcher) { dao.deleteAll() }

    private fun AppLogEntity.toDomain() = AppLogEntry(
        id = id,
        timestamp = timestamp,
        level = runCatching { LogLevel.valueOf(level) }.getOrDefault(LogLevel.INFO),
        type = parseType(type) ?: LogType.SISTEMA,
        title = title,
        message = message,
        detail = detail,
        tcgdexId = tcgdexId,
    )

    private fun parseType(raw: String): LogType? = runCatching { LogType.valueOf(raw) }.getOrNull()

    private companion object {
        const val TAG = "PokeScanLogs"
        const val PRUNE_EVERY = 50
        const val MAX_ROWS = 5_000
        const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000
        const val MAX_TITLE = 200
        const val MAX_MESSAGE = 1_000
        const val MAX_DETAIL = 4_000
    }
}
