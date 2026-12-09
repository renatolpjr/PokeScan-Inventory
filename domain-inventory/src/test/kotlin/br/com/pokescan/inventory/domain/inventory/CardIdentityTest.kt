package br.com.pokescan.inventory.domain.inventory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardIdentityTest {

    @Test
    fun `completa o total com zeros na largura do numero`() {
        assertThat(CardIdentity.fullNumber("041", 86)).isEqualTo("041/086")
        assertThat(CardIdentity.fullNumber("41", 86)).isEqualTo("41/86")
        assertThat(CardIdentity.fullNumber("065", 103)).isEqualTo("065/103")
        assertThat(CardIdentity.fullNumber("210", 198)).isEqualTo("210/198")
    }

    @Test
    fun `numero com letras ou sem total fica como esta`() {
        assertThat(CardIdentity.fullNumber("TG05", 30)).isEqualTo("TG05")
        assertThat(CardIdentity.fullNumber("041", null)).isEqualTo("041")
        assertThat(CardIdentity.fullNumber(" ", 86)).isNull()
    }

    @Test
    fun `resumo junta sigla numero e colecao`() {
        assertThat(CardIdentity("Caos Ascendente", "CRI", "041/086").summary)
            .isEqualTo("CRI 041/086 · Caos Ascendente")
        assertThat(CardIdentity("Caos Ascendente", null, null).summary).isEqualTo("Caos Ascendente")
    }

    @Test
    fun `PokeWallet completa os zeros do numero pela largura do total`() {
        assertThat(CardIdentity.fullNumber("36", 103, padNumberToTotal = true)).isEqualTo("036/103")
        assertThat(CardIdentity.fullNumber("246", 208, padNumberToTotal = true)).isEqualTo("246/208")
        assertThat(CardIdentity.fullNumber("36", 103)).isEqualTo("36/103")
    }

    @Test
    fun `troca o total aprendido errado mantendo a largura impressa`() {
        assertThat(CardIdentity.replaceTotal("012/070", 70, 71)).isEqualTo("012/071")
        assertThat(CardIdentity.replaceTotal("12/70", 70, 71)).isEqualTo("12/71")
        // Outro total ou sem total: não mexe.
        assertThat(CardIdentity.replaceTotal("012/086", 70, 71)).isNull()
        assertThat(CardIdentity.replaceTotal("012", 70, 71)).isNull()
    }
}
