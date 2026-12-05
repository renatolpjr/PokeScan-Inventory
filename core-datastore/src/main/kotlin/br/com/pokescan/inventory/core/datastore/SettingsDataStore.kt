package br.com.pokescan.inventory.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.CatalogSettings
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.CsvEncoding
import br.com.pokescan.inventory.core.model.CsvMode
import br.com.pokescan.inventory.core.model.CsvSeparator
import br.com.pokescan.inventory.core.model.ExportSettings
import br.com.pokescan.inventory.core.model.MarketPriceField
import br.com.pokescan.inventory.core.model.PriceFormat
import br.com.pokescan.inventory.core.model.ProductStatus
import br.com.pokescan.inventory.core.model.RecognitionSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pokescan_settings")

class SettingsDataStore(private val store: DataStore<Preferences>) {

    val exportSettings: Flow<ExportSettings> = store.data.map { prefs ->
        ExportSettings(
            status = ProductStatus.valueOf(prefs[Keys.STATUS] ?: ProductStatus.DRAFT.name),
            stockMin = prefs[Keys.STOCK_MIN] ?: 2,
            priceFormat = PriceFormat.valueOf(prefs[Keys.PRICE_FORMAT] ?: PriceFormat.BR.name),
            csvIncludeBom = prefs[Keys.CSV_INCLUDE_BOM] ?: true,
            // Chave nova: a antiga gravava ENXUTO (sem nome/coleção) como padrão.
            csvMode = prefs[Keys.CSV_MODE_V2]?.let { enumOrNull<CsvMode>(it) } ?: CsvMode.COMPLETO,
            csvMarketPrice = prefs[Keys.CSV_MARKET_PRICE]?.let { enumOrNull<MarketPriceField>(it) }
                ?: MarketPriceField.AVG,
            csvEncoding = prefs[Keys.CSV_ENCODING]?.let { enumOrNull<CsvEncoding>(it) }
                ?: if (prefs[Keys.CSV_INCLUDE_BOM] == false) CsvEncoding.UTF8 else CsvEncoding.UTF8_BOM,
            csvSeparator = prefs[Keys.CSV_SEPARATOR]?.let { enumOrNull<CsvSeparator>(it) } ?: CsvSeparator.COMMA,
        )
    }

    val catalogSettings: Flow<CatalogSettings> = store.data.map { prefs ->
        CatalogSettings(
            catalogLanguage = migrateCatalogLanguage(prefs[Keys.CATALOG_LANGUAGE]),
            defaultCondition = Condition.valueOf(prefs[Keys.DEFAULT_CONDITION] ?: Condition.NM.name),
            defaultCardVersion = CardVersion.valueOf(prefs[Keys.DEFAULT_CARD_VERSION] ?: CardVersion.NORMAL.name),
            defaultLanguage = prefs[Keys.DEFAULT_LANGUAGE] ?: "Português",
        )
    }

    val recognitionSettings: Flow<RecognitionSettings> = store.data.map { prefs ->
        RecognitionSettings(
            lowConfidenceFallbackEnabled = prefs[Keys.LOW_CONFIDENCE_FALLBACK_ENABLED] ?: false,
            lowConfidenceFallbackConsent = prefs[Keys.LOW_CONFIDENCE_FALLBACK_CONSENT] ?: false,
            autoApproveThreshold = RecognitionSettings.clampThreshold(
                prefs[Keys.AUTO_APPROVE_THRESHOLD] ?: RecognitionSettings.DEFAULT_AUTO_APPROVE_THRESHOLD,
            ),
        )
    }

    /** Confiança mínima para aprovação automática (padrão 60%). */
    suspend fun setAutoApproveThreshold(value: Int) {
        store.edit { prefs -> prefs[Keys.AUTO_APPROVE_THRESHOLD] = RecognitionSettings.clampThreshold(value) }
    }

    /** Sincronização semanal automática do catálogo (padrão: ligada). */
    val catalogAutoSync: Flow<Boolean> = store.data.map { prefs -> prefs[Keys.CATALOG_AUTO_SYNC] ?: true }

    suspend fun setCatalogAutoSync(enabled: Boolean) {
        store.edit { prefs -> prefs[Keys.CATALOG_AUTO_SYNC] = enabled }
    }

    /**
     * Fotos das cartas reconhecidas vão para Imagens/PokeScan/<lote>/<SKU>.jpg (padrão: ligada).
     */
    val organizePhotosBySku: Flow<Boolean> = store.data.map { prefs -> prefs[Keys.ORGANIZE_PHOTOS_BY_SKU] ?: true }

    suspend fun setOrganizePhotosBySku(enabled: Boolean) {
        store.edit { prefs -> prefs[Keys.ORGANIZE_PHOTOS_BY_SKU] = enabled }
    }

    /** Fonte do catálogo de um idioma ("TCGDEX" ou "POKEWALLET"); padrão TCGdex. */
    fun catalogSource(language: String): Flow<String> = store.data.map { prefs ->
        prefs[catalogSourceKey(language)] ?: defaultCatalogSource(language)
    }

    /**
     * Padrão sem escolha gravada: PokéWallet para o chinês (a TCGdex só tem o chinês tradicional,
     * com poucas coleções e dados ruins), TCGdex para os demais. A escolha explícita é respeitada.
     */
    fun defaultCatalogSource(language: String): String = if (language.startsWith("zh")) "POKEWALLET" else "TCGDEX"

    suspend fun setCatalogSource(language: String, source: String) {
        store.edit { prefs -> prefs[catalogSourceKey(language)] = source }
    }

    private fun catalogSourceKey(language: String) = stringPreferencesKey("catalogSource_$language")

    /** Validade dos preços do MYP Cards, em horas (padrão: 24). */
    val priceMaxAgeHours: Flow<Int> = store.data.map { prefs ->
        prefs[Keys.PRICE_MAX_AGE_HOURS] ?: DEFAULT_PRICE_MAX_AGE_HOURS
    }

    suspend fun setPriceMaxAgeHours(hours: Int) {
        store.edit { prefs -> prefs[Keys.PRICE_MAX_AGE_HOURS] = hours.coerceIn(1, 24 * 30) }
    }

    suspend fun updateExportSettings(value: ExportSettings) {
        store.edit { prefs ->
            prefs[Keys.STATUS] = value.status.name
            prefs[Keys.STOCK_MIN] = value.stockMin
            prefs[Keys.PRICE_FORMAT] = value.priceFormat.name
            prefs[Keys.CSV_INCLUDE_BOM] = value.csvEncoding == CsvEncoding.UTF8_BOM
            prefs[Keys.CSV_MODE_V2] = value.csvMode.name
            prefs[Keys.CSV_MARKET_PRICE] = value.csvMarketPrice.name
            prefs[Keys.CSV_ENCODING] = value.csvEncoding.name
            prefs[Keys.CSV_SEPARATOR] = value.csvSeparator.name
        }
    }

    suspend fun setCsvMarketPrice(value: MarketPriceField) {
        store.edit { prefs -> prefs[Keys.CSV_MARKET_PRICE] = value.name }
    }

    suspend fun updateCatalogSettings(value: CatalogSettings) {
        store.edit { prefs ->
            prefs[Keys.CATALOG_LANGUAGE] = value.catalogLanguage
            prefs[Keys.DEFAULT_CONDITION] = value.defaultCondition.name
            prefs[Keys.DEFAULT_CARD_VERSION] = value.defaultCardVersion.name
            prefs[Keys.DEFAULT_LANGUAGE] = value.defaultLanguage
        }
    }

    suspend fun updateRecognitionSettings(value: RecognitionSettings) {
        store.edit { prefs ->
            prefs[Keys.LOW_CONFIDENCE_FALLBACK_ENABLED] = value.lowConfidenceFallbackEnabled
            prefs[Keys.LOW_CONFIDENCE_FALLBACK_CONSENT] = value.lowConfidenceFallbackConsent
        }
    }

    companion object {
        private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? =
            runCatching { enumValueOf<T>(name) }.getOrNull()

        fun fromContext(context: Context): SettingsDataStore = SettingsDataStore(context.dataStore)

        const val DEFAULT_PRICE_MAX_AGE_HOURS = 24

        /**
         * Na TCGdex, `pt-br` contém só o TCG Pocket (digital); o TCG físico em português é `pt`.
         * Versões anteriores gravavam `pt-br` como padrão: migra para `pt`.
         */
        internal fun migrateCatalogLanguage(stored: String?): String = when (stored) {
            null, "pt-br" -> "pt"
            else -> stored
        }
    }

    private object Keys {
        val STATUS = stringPreferencesKey("status")
        val STOCK_MIN = intPreferencesKey("stockMin")
        val PRICE_FORMAT = stringPreferencesKey("priceFormat")
        val CSV_INCLUDE_BOM = booleanPreferencesKey("csvIncludeBom")
        val CSV_MODE_V2 = stringPreferencesKey("csvModeV2")
        val CSV_ENCODING = stringPreferencesKey("csvEncoding")
        val CSV_SEPARATOR = stringPreferencesKey("csvSeparator")
        val CSV_MARKET_PRICE = stringPreferencesKey("csvMarketPrice")
        val CATALOG_LANGUAGE = stringPreferencesKey("catalogLanguage")
        val CATALOG_AUTO_SYNC = booleanPreferencesKey("catalogAutoSync")
        val ORGANIZE_PHOTOS_BY_SKU = booleanPreferencesKey("organizePhotosBySku")
        val PRICE_MAX_AGE_HOURS = intPreferencesKey("priceMaxAgeHours")
        val DEFAULT_CONDITION = stringPreferencesKey("defaultCondition")
        val DEFAULT_CARD_VERSION = stringPreferencesKey("defaultCardVersion")
        val DEFAULT_LANGUAGE = stringPreferencesKey("defaultLanguage")
        val LOW_CONFIDENCE_FALLBACK_ENABLED = booleanPreferencesKey("lowConfidenceFallbackEnabled")
        val LOW_CONFIDENCE_FALLBACK_CONSENT = booleanPreferencesKey("lowConfidenceFallbackConsent")
        val AUTO_APPROVE_THRESHOLD = intPreferencesKey("autoApproveThreshold")
    }
}
