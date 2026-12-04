package br.com.pokescan.inventory.feature.settings.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LogDetailSectionsTest {

    @Test
    fun `divide o detalhe em requisicao resposta e tempo`() {
        val secoes = secoesDoDetalhe(
            "Tentativa 1\n\n## Requisição\nGET https://x\n\n## Resposta\nStatus: 200\n{}\n\n## Tempo\n240 ms",
        )
        assertThat(secoes.map { it.titulo }).containsExactly(null, "Requisição", "Resposta", "Tempo").inOrder()
        assertThat(secoes[2].texto).isEqualTo("Status: 200\n{}")
        assertThat(secoes[3].texto).isEqualTo("240 ms")
    }

    @Test
    fun `detalhe sem secoes vira uma so`() {
        assertThat(secoesDoDetalhe("texto simples").single()).isEqualTo(SecaoDetalhe(null, "texto simples"))
        assertThat(secoesDoDetalhe(null)).isEmpty()
    }
}
