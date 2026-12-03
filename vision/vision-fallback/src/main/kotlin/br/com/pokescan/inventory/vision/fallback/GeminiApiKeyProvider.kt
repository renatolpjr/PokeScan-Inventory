package br.com.pokescan.inventory.vision.fallback

import br.com.pokescan.inventory.core.security.SecretStore
import javax.inject.Inject

/**
 * Fornece a API key do Gemini em tempo de execução.
 *
 * A chave nunca é embutida no APK (sem BuildConfig): ela é digitada pelo usuário
 * e fica criptografada pelo [SecretStore] (Android Keystore).
 */
fun interface GeminiApiKeyProvider {
    fun apiKey(): String?
}

class SecretStoreGeminiApiKeyProvider @Inject constructor(
    private val secretStore: SecretStore,
) : GeminiApiKeyProvider {
    override fun apiKey(): String? = runCatching { secretStore.read() }.getOrNull()
}
