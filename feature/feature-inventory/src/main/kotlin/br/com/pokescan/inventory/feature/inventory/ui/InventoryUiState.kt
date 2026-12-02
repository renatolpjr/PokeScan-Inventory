package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.core.model.ReviewStatus

enum class IndicadorConfianca {
    ALTA,
    REVISAR,
    BAIXA,
}

data class InventoryCardListItem(
    val id: String,
    val batchId: String,
    val imagemUri: String?,
    val nome: String,
    val numeroColecao: String,
    val colecao: String? = null,
    val quantidade: Int,
    val confianca: Int,
    val indicador: IndicadorConfianca,
    val reviewStatus: ReviewStatus,
)

data class InventoryBatchSection(
    val batchId: String,
    val nomeLote: String,
    val itens: List<InventoryCardListItem>,
)

data class InventoryUiState(
    val carregando: Boolean = true,
    val secoes: List<InventoryBatchSection> = emptyList(),
    val totalCartas: Int = 0,
    val totalPendentesRevisao: Int = 0,
    val mensagemVazia: String = "Nenhuma carta registrada ainda. Capture ou importe imagens para começar.",
)

data class CardDetailUiState(
    val carregando: Boolean = true,
    val itemId: String = "",
    val imagemUri: String? = null,
    val nome: String = "",
    val colecao: String = "",
    val numero: String = "",
    val raridade: String = "",
    val idioma: String = "Português",
    val condicao: String = "NM",
    val quantidade: String = "1",
    val sku: String = "",
    val preco: String = "",
    val confianca: Int = 0,
    val reviewStatus: ReviewStatus = ReviewStatus.NEEDS_REVIEW,
    val podeSalvar: Boolean = false,
    val podeExcluir: Boolean = false,
)

data class QuickReviewUiState(
    val carregando: Boolean = true,
    val itemAtual: InventoryCardListItem? = null,
    val candidatos: List<CandidatoRapidoUi> = emptyList(),
    val indiceAtual: Int = 0,
    val total: Int = 0,
    val confirmados: Int = 0,
    val pulados: Int = 0,
    val finalizado: Boolean = false,
)

data class CandidatoRapidoUi(
    val tcgdexId: String,
    val nome: String,
    val numeroColecao: String,
    val colecao: String? = null,
    val raridade: String?,
    val imagemUrl: String?,
)
