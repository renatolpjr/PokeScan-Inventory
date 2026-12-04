package br.com.pokescan.inventory.core.security

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SecureStorage {
    fun put(key: String, value: String)
    fun get(key: String): String?
    fun remove(key: String)
    fun contains(key: String): Boolean
}

class SecretStore(
    private val storage: SecureStorage,
    private val cryptoManager: CryptoManager,
    /** Nome da entrada; permite guardar mais de um segredo (Gemini, token do MYP Cards). */
    private val secretKey: String = DEFAULT_SECRET_KEY,
) {
    private val hasKeyFlow = MutableStateFlow(storage.contains(secretKey))

    fun save(value: String) {
        storage.put(secretKey, cryptoManager.encrypt(value))
        hasKeyFlow.value = true
    }

    fun read(): String? {
        val encrypted = storage.get(secretKey) ?: return null
        return cryptoManager.decrypt(encrypted)
    }

    fun delete() {
        storage.remove(secretKey)
        hasKeyFlow.value = false
    }

    fun observeHasKey(): Flow<Boolean> = hasKeyFlow.asStateFlow()

    companion object {
        const val DEFAULT_SECRET_KEY = "encrypted_api_key"
        const val MYP_CARDS_TOKEN_KEY = "encrypted_mypcards_token"
        const val POKEWALLET_KEY = "encrypted_pokewallet_key"
    }
}

class InMemorySecureStorage : SecureStorage {
    private val data = mutableMapOf<String, String>()

    override fun put(key: String, value: String) {
        data[key] = value
    }

    override fun get(key: String): String? = data[key]

    override fun remove(key: String) {
        data.remove(key)
    }

    override fun contains(key: String): Boolean = data.containsKey(key)
}
