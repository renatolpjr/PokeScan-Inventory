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
) {
    private val hasKeyFlow = MutableStateFlow(storage.contains(SECRET_KEY))

    fun save(value: String) {
        storage.put(SECRET_KEY, cryptoManager.encrypt(value))
        hasKeyFlow.value = true
    }

    fun read(): String? {
        val encrypted = storage.get(SECRET_KEY) ?: return null
        return cryptoManager.decrypt(encrypted)
    }

    fun delete() {
        storage.remove(SECRET_KEY)
        hasKeyFlow.value = false
    }

    fun observeHasKey(): Flow<Boolean> = hasKeyFlow.asStateFlow()

    private companion object {
        private const val SECRET_KEY = "encrypted_api_key"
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
