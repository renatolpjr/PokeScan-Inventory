package br.com.pokescan.inventory.domain.recognition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SetCodeMatcherTest {

    @Test
    fun `leituras tortas reais ficam perto da sigla certa`() {
        assertThat(SetCodeMatcher.distance("J301C", "30THC")).isEqualTo(1.5) // J = regulamentação, 1 ↔ T, falta o H
        assertThat(SetCodeMatcher.distance("J30HC", "30THC")).isEqualTo(1.0)
        assertThat(SetCodeMatcher.distance("HV95C", "CSV9.5C")).isEqualTo(2.0)
        assertThat(SetCodeMatcher.distance("CSV9.5C", "CSV9.5C")).isEqualTo(0.0)
    }

    @Test
    fun `escolhe a mais proxima so se for unica e perto`() {
        val codes = listOf("245" to "30THC", "1" to "151C", "240" to "CBB4C")
        assertThat(SetCodeMatcher.best("J301C", codes)).isEqualTo("245")
        assertThat(SetCodeMatcher.best("QQQQQC", codes)).isNull()
        assertThat(SetCodeMatcher.best("CBB4C", codes + ("241" to "CBB4C"))).isNull()
    }
}
