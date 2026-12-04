package br.com.pokescan.inventory.domain.inventory.logging

import kotlinx.coroutines.flow.Flow

enum class LogLevel(val label: String) { INFO("Info"), AVISO("Aviso"), ERRO("Erro") }

/** Processo que gerou o registro (filtro "Tipo" da tela de registros). */
enum class LogType(val label: String) {
    PRECO("Preços"),
    DADOS_CARTA("Dados da carta"),
    RECONHECIMENTO("Reconhecimento"),
    CATALOGO("Catálogo"),
    EXPORTACAO("Exportação"),
    SISTEMA("Sistema"),
}

data class AppLogEntry(
    val id: Long,
    val timestamp: Long,
    val level: LogLevel,
    val type: LogType,
    /** Assunto curto: nome da carta, coleção, arquivo... */
    val title: String,
    val message: String,
    val detail: String? = null,
    val tcgdexId: String? = null,
)

data class AppLogFilter(
    val query: String = "",
    val type: LogType? = null,
    val level: LogLevel? = null,
    val from: Long = 0L,
    val to: Long = Long.MAX_VALUE,
    val limit: Int = 500,
)

/** Grava registros; nunca lança exceção (registro não pode derrubar o processo principal). */
interface AppLogger {
    suspend fun log(
        level: LogLevel,
        type: LogType,
        title: String,
        message: String,
        detail: String? = null,
        tcgdexId: String? = null,
    )
}

interface AppLogRepository : AppLogger {
    fun observe(filter: AppLogFilter): Flow<List<AppLogEntry>>
    fun observeCountByType(): Flow<Map<LogType, Int>>
    suspend fun clear()
}

/** Para testes e para quem não precisa registrar. */
object NoOpAppLogger : AppLogger {
    override suspend fun log(
        level: LogLevel,
        type: LogType,
        title: String,
        message: String,
        detail: String?,
        tcgdexId: String?,
    ) = Unit
}
