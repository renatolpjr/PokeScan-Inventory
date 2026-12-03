package br.com.pokescan.inventory.core.security

import android.content.Context
import android.content.SharedPreferences

/**
 * Armazenamento persistente para valores JÁ criptografados pelo [CryptoManager].
 * O texto em claro nunca é gravado aqui.
 */
class SharedPreferencesSecureStorage(
    private val prefs: SharedPreferences,
) : SecureStorage {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun get(key: String): String? = prefs.getString(key, null)

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun contains(key: String): Boolean = prefs.contains(key)

    private companion object {
        const val PREFS_NAME = "pokescan_secure_store"
    }
}
