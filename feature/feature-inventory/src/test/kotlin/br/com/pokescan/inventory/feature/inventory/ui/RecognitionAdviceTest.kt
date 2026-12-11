package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.RecognitionIssue
import br.com.pokescan.inventory.core.model.ReviewStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecognitionAdviceTest {

    @Test
    fun `todo motivo tem titulo e texto`() {
        RecognitionIssue.entries.forEach { issue ->
            val sugestao = RecognitionAdvice.para(RecognitionDiagnosis(issue, "x"))
            assertThat(sugestao.titulo).isNotEmpty()
            assertThat(sugestao.texto).isNotEmpty()
        }
    }

    @Test
    fun `texto ilegivel sugere nova foto e edicao manual`() {
        val sugestao = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL))
        assertThat(sugestao.texto).contains("reflexo")
        assertThat(sugestao.acao).isEqualTo(AcaoSugerida.EDITAR_MANUALMENTE)
    }

    @Test
    fun `texto ilegivel leva o que foi lido para a tela`() {
        val lido = "coleção S120 · número 76/72 · releitura do rodapé \"S120 E TOIT2 AR\""
        val sugestao = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL, lido))
        assertThat(sugestao.lido).isEqualTo(lido)
        // O resumo agrupa por motivo, sem o texto lido de cada foto.
        val itens = listOf(item("a", sugestao), item("b", sugestao.copy(lido = "outro")))
        assertThat(resumirMotivos(itens).single().second).isEqualTo(2)
    }

    @Test
    fun `catalogo ausente cita o idioma e leva ao catalogo`() {
        val sugestao = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.CATALOGO_IDIOMA_AUSENTE, "zh-tw"))
        assertThat(sugestao.titulo).contains("zh-tw")
        assertThat(sugestao.acao).isEqualTo(AcaoSugerida.ABRIR_CATALOGO)
    }

    @Test
    fun `foto que nao abre nao oferece acao`() {
        val sugestao = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.RECORTE_FALHOU, "foto"))
        assertThat(sugestao.acao).isNull()
    }

    @Test
    fun `resumo agrupa por motivo e ordena pela quantidade`() {
        val ilegivel = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.TEXTO_ILEGIVEL))
        val chines = RecognitionAdvice.para(RecognitionDiagnosis(RecognitionIssue.CATALOGO_IDIOMA_AUSENTE, "zh-tw"))
        val itens = listOf(item("1", ilegivel), item("2", chines), item("3", chines), item("4", null))

        assertThat(resumirMotivos(itens)).containsExactly(chines to 2, ilegivel to 1).inOrder()
    }

    private fun item(id: String, sugestao: SugestaoReconhecimento?) = InventoryCardListItem(
        id = id,
        batchId = "b",
        imagemUri = null,
        nome = "Carta não identificada",
        numeroColecao = "",
        quantidade = 1,
        confianca = 0,
        indicador = IndicadorConfianca.BAIXA,
        reviewStatus = ReviewStatus.UNIDENTIFIED,
        sugestao = sugestao,
    )
}
