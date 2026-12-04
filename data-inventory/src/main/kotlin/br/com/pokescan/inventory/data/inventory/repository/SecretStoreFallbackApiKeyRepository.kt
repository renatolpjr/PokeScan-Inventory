package br.com.pokescan.inventory.data.inventory.repository

import kotlinx.coroutines.CoroutineDispatcher
import br.com.pokescan.inventory.core.common.PokeScanDispatchers
import br.com.pokescan.inventory.core.common.Dispatcher
import br.com.pokescan.inventory.core.security.SecretStore
import br.com.pokescan.inventory.domain.inventory.FallbackApiKeyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

class SecretStoreFallbackApiKeyRepository @Inject constructor(
    private val secretStore: SecretStore,
    @Dispatcher(PokeScanDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : FallbackApiKeyRepository {

    override fun observeHasKey(): Flow<Boolean> = secretStore.observeHasKey()

    override suspend fun saveKey(apiKey: String) {
        withContext(ioDispatcher) { secretStore.save(apiKey) }
    }

    override suspend fun clearKey() {
        withContext(ioDispatcher) { secretStore.delete() }
    }
}
