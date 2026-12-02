package br.com.pokescan.inventory.core.security

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SecretStoreTest {
    @Test
    fun `round trip cifra e decifra com provider de teste`() {
        val storage = InMemorySecureStorage()
        val crypto = JvmAesGcmCryptoManager(ByteArray(32) { (it + 1).toByte() })
        val store = SecretStore(storage, crypto)

        store.save("minha-chave-secreta")

        assertThat(store.read()).isEqualTo("minha-chave-secreta")
        assertThat(storage.get("encrypted_api_key")).isNotEqualTo("minha-chave-secreta")
    }

    @Test
    fun `save read delete observe`() = runTest {
        val store = SecretStore(
            storage = InMemorySecureStorage(),
            cryptoManager = JvmAesGcmCryptoManager(ByteArray(32) { 7 }),
        )

        assertThat(store.observeHasKey().first()).isFalse()

        store.save("abc")
        assertThat(store.observeHasKey().first()).isTrue()
        assertThat(store.read()).isEqualTo("abc")

        store.delete()
        assertThat(store.observeHasKey().first()).isFalse()
        assertThat(store.read()).isNull()
    }
}
