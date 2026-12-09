package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.RecognitionDiagnosis
import br.com.pokescan.inventory.core.model.RecognitionIssue
import br.com.pokescan.inventory.domain.inventory.CatalogLanguages

/** Ação que a sugestão oferece como botão. */
enum class AcaoSugerida(val rotulo: String) {
    ABRIR_CATALOGO("Abrir Catálogo"),
    EDITAR_MANUALMENTE("Editar manualmente"),
}

/** O que dizer ao usuário sobre uma carta não identificada (ou incerta) e o que ele pode fazer. */
data class SugestaoReconhecimento(
    val titulo: String,
    val texto: String,
    val acao: AcaoSugerida? = null,
    /** O que o reconhecimento leu da foto (sigla, número, nome, texto do rodapé), para conferir o motivo. */
    val lido: String? = null,
)

object RecognitionAdvice {

    private const val DICA_FOTO =
        "Tire a foto de novo sem o sleeve (ou com ele bem limpo), com luz difusa e sem reflexo do holo, " +
            "com a carta reta ocupando a maior parte da foto."

    fun para(diagnostico: RecognitionDiagnosis): SugestaoReconhecimento = when (diagnostico.issue) {
        RecognitionIssue.TEXTO_ILEGIVEL -> SugestaoReconhecimento(
            titulo = "Não consegui ler o texto da carta",
            texto = "$DICA_FOTO Depois exclua esta foto, ou preencha os dados à mão.",
            acao = AcaoSugerida.EDITAR_MANUALMENTE,
            lido = diagnostico.detail,
        )

        RecognitionIssue.RECORTE_FALHOU -> if (diagnostico.detail == "foto") {
            SugestaoReconhecimento(
                titulo = "Não consegui abrir a foto",
                texto = "O arquivo pode ter sido apagado ou estar corrompido. Capture ou importe a carta de novo.",
            )
        } else {
            SugestaoReconhecimento(
                titulo = "Não encontrei as bordas da carta",
                texto = "Fotografe sobre um fundo liso de cor diferente da carta, sem dedos sobre as bordas, " +
                    "enquadrando na moldura 63×88. $DICA_FOTO",
                acao = AcaoSugerida.EDITAR_MANUALMENTE,
                lido = diagnostico.detail,
            )
        }

        RecognitionIssue.CATALOGO_IDIOMA_AUSENTE -> {
            val idioma = diagnostico.detail ?: "?"
            val nome = CatalogLanguages.displayName(idioma)
            SugestaoReconhecimento(
                titulo = "Catálogo em $nome ($idioma) não sincronizado",
                texto = "A carta parece estar em $nome. Sincronize o catálogo $idioma na aba Catálogo e " +
                    "depois toque em Reprocessar.",
                acao = AcaoSugerida.ABRIR_CATALOGO,
            )
        }

        RecognitionIssue.COLECAO_NAO_SINCRONIZADA -> {
            val sigla = diagnostico.detail ?: "lida"
            SugestaoReconhecimento(
                titulo = "Coleção $sigla não está no catálogo",
                texto = "Li a sigla $sigla, mas essa coleção não está sincronizada. Atualize o catálogo na aba " +
                    "Catálogo e depois toque em Reprocessar.",
                acao = AcaoSugerida.ABRIR_CATALOGO,
            )
        }

        RecognitionIssue.SEM_CANDIDATAS -> SugestaoReconhecimento(
            titulo = "Nenhuma carta do catálogo bate" + (diagnostico.detail?.let { " (li: $it)" } ?: ""),
            texto = "Confira se o catálogo do idioma da carta está sincronizado e reprocesse. Se o número " +
                "lido estiver errado, uma foto mais nítida do rodapé resolve; ou preencha os dados à mão.",
            acao = AcaoSugerida.ABRIR_CATALOGO,
        )

        RecognitionIssue.BAIXA_CONFIANCA -> SugestaoReconhecimento(
            titulo = "Reconhecimento incerto",
            texto = "Confira a sugestão: toque na carta certa entre as candidatas ou edite manualmente. " +
                "Uma foto nítida do rodapé (sigla e número) permite a aprovação automática.",
            lido = diagnostico.detail,
        )
    }
}
