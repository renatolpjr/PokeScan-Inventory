package br.com.pokescan.inventory.domain.inventory

import kotlinx.coroutines.flow.Flow

data class CatalogSetInfo(
    val id: String,
    val language: String,
    val name: String,
    val printedCode: String?,
    val printedTotal: Int?,
    val total: Int?,
    val syncedCards: Int,
    /** null = cartas ainda não baixadas. */
    val lastSyncedAt: Long?,
    val releaseDate: String?,
    val logoUrl: String?,
    val symbolUrl: String?,
) {
    /** Total esperado de cartas (inclui secretas); usa o impresso se a API não informar. */
    val expectedCards: Int? get() = total ?: printedTotal
    val isComplete: Boolean get() = expectedCards != null && syncedCards >= expectedCards!!
}

data class CatalogCardInfo(
    val id: String,
    val localId: String,
    val name: String,
    /** URL base da imagem na TCGdex (sem `/low.webp`); null se a carta não tem imagem. */
    val imageBaseUrl: String?,
    /** Nome impresso em ideogramas/kana quando [name] é a versão latina. */
    val originalName: String? = null,
)

/** WAITING_QUOTA: sincronização pela PokéWallet pausada até a cota liberar ([CatalogSyncStatus.resumeAt]). */
enum class CatalogSyncState { IDLE, QUEUED, RUNNING, WAITING_RETRY, WAITING_QUOTA, FAILED }

data class CatalogSyncStatus(
    val state: CatalogSyncState = CatalogSyncState.IDLE,
    /** Idioma em sincronização (null = todos/nenhum). */
    val language: String? = null,
    /** Coleção sendo sincronizada individualmente (null = sincronização completa). */
    val setId: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val currentSetName: String? = null,
    /** Quando a sincronização pausada pela cota da PokéWallet volta (epoch ms). */
    val resumeAt: Long? = null,
) {
    val isActive: Boolean
        get() = state == CatalogSyncState.RUNNING || state == CatalogSyncState.QUEUED ||
            state == CatalogSyncState.WAITING_RETRY
}

interface CatalogRepository {
    fun observeSets(language: String): Flow<List<CatalogSetInfo>>
    fun observeSet(language: String, setId: String): Flow<CatalogSetInfo?>
    fun observeCards(language: String, setId: String): Flow<List<CatalogCardInfo>>
    fun observeSyncStatus(): Flow<CatalogSyncStatus>
    fun observeAutoSyncEnabled(): Flow<Boolean>
    suspend fun setAutoSyncEnabled(enabled: Boolean)

    /** Sincroniza os 4 catálogos principais agora. */
    fun syncAll()
    fun syncLanguage(language: String)
    fun syncSet(language: String, setId: String)

    /** Fonte escolhida para o catálogo de um idioma (padrão TCGdex). */
    fun observeSource(language: String): Flow<CatalogSource>
    suspend fun setSource(language: String, source: CatalogSource)
}
