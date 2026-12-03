package br.com.pokescan.inventory.data.inventory.repository

import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.domain.inventory.FallbackApiKeyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

class SecretStoreFallbackApiKeyRepository @Inject constructor(
    private val secretStore: SecretStore,
) : FallbackApiKeyRepository {

    override fun observeHasKey(): Flow<Boolean> = secretStore.observeHasKey()

    override suspend fun saveKey(apiKey: String) {
        withContext(Dispatchers.IO) { secretStore.save(apiKey) }
    }

    override suspend fun clearKey() {
        withContext(Dispatchers.IO) { secretStore.delete() }
    }
}
