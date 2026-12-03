package br.com.pokescan.inventory.feature.catalog.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.pokescan.inventory.domain.inventory.CatalogCardInfo
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages
import br.com.pokescan.inventory.domain.inventory.CatalogRepository
import br.com.pokescan.inventory.domain.inventory.CatalogSetInfo
import br.com.pokescan.inventory.domain.inventory.CatalogSyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer
import javax.inject.Inject

data class CatalogUiState(
    val loading: Boolean = true,
    val languages: List<String> = CatalogLanguages.PRIMARY_CATALOGS,
    val language: String = CatalogLanguages.PRIMARY_CATALOGS.first(),
    val query: String = "",
    val sets: List<CatalogSetInfo> = emptyList(),
    val totalSets: Int = 0,
    val totalCards: Int = 0,
    val syncedSets: Int = 0,
    val syncStatus: CatalogSyncStatus = CatalogSyncStatus(),
    val autoSyncEnabled: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val repository: CatalogRepository,
) : ViewModel() {

    private val language = MutableStateFlow(CatalogLanguages.PRIMARY_CATALOGS.first())
    private val query = MutableStateFlow("")

    val uiState: StateFlow<CatalogUiState> = combine(
        language,
        query,
        language.flatMapLatest { repository.observeSets(it) },
        repository.observeSyncStatus(),
        repository.observeAutoSyncEnabled(),
    ) { lang, text, sets, status, autoSync ->
        val needle = normalize(text)
        CatalogUiState(
            loading = false,
            language = lang,
            query = text,
            sets = if (needle.isBlank()) {
                sets
            } else {
                sets.filter { set ->
                    normalize(set.name).contains(needle) ||
                        set.id.contains(needle, ignoreCase = true) ||
                        set.printedCode?.contains(needle, ignoreCase = true) == true
                }
            },
            totalSets = sets.size,
            totalCards = sets.sumOf { it.syncedCards },
            syncedSets = sets.count { it.lastSyncedAt != null },
            syncStatus = status,
            autoSyncEnabled = autoSync,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogUiState())

    fun selecionarIdioma(value: String) {
        language.value = value
    }

    fun buscar(value: String) {
        query.value = value
    }

    fun sincronizarTudo() = repository.syncAll()

    fun sincronizarIdioma() = repository.syncLanguage(language.value)

    fun sincronizarColecao(setId: String) = repository.syncSet(language.value, setId)

    fun alternarSincronizacaoAutomatica(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoSyncEnabled(enabled) }
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD).replace(DIACRITICS, "")

    private companion object {
        val DIACRITICS = "\\p{Mn}+".toRegex()
    }
}

data class CatalogSetUiState(
    val loading: Boolean = true,
    val set: CatalogSetInfo? = null,
    val cards: List<CatalogCardInfo> = emptyList(),
    val syncStatus: CatalogSyncStatus = CatalogSyncStatus(),
) {
    /** Esta coleção (ou o idioma dela inteiro) está sendo sincronizada agora. */
    val syncingThisSet: Boolean
        get() = syncStatus.isActive && set != null &&
            (syncStatus.setId == set.id || (syncStatus.setId == null && syncStatus.language in listOf(null, set.language)))
}

@HiltViewModel
class CatalogSetViewModel @Inject constructor(
    private val repository: CatalogRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val language: String = checkNotNull(savedStateHandle["language"])
    private val setId: String = checkNotNull(savedStateHandle["setId"])

    val uiState: StateFlow<CatalogSetUiState> = combine(
        repository.observeSet(language, setId),
        repository.observeCards(language, setId),
        repository.observeSyncStatus(),
    ) { set, cards, status ->
        CatalogSetUiState(loading = false, set = set, cards = cards, syncStatus = status)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogSetUiState())

    fun sincronizar() = repository.syncSet(language, setId)
}

/** Nome do idioma do catálogo para a interface. */
fun catalogLanguageLabel(code: String): String = when (code) {
    "pt" -> "Português"
    "en" -> "Inglês"
    "ja" -> "Japonês"
    "zh-tw" -> "Chinês"
    else -> code
}
