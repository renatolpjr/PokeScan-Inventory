package br.com.pokescan.inventory.feature.inventory.ui

import br.com.pokescan.inventory.domain.inventory.CardIdentity
import br.com.pokescan.inventory.domain.inventory.CardMatch
import br.com.pokescan.inventory.domain.inventory.SetSuggestion
import br.com.pokescan.inventory.core.model.ReviewStatus

/**
 * Selo da carta na lista. "Revisar" só para carta da aba Revisar ([ReviewRules.precisaRevisar]); as
 * aprovadas automaticamente mostram a confiança (Alta/Média), as não identificadas "Baixa".
 */
enum class IndicadorConfianca {
    ALTA,

    /** Aprovada automaticamente com confiança abaixo de 85% (acima do limite de Ajustes): pronta. */
    MEDIA,
    REVISAR,
    BAIXA,

    /** Conferida pelo usuário ("Marcar revisado"/confirmada): vale mais que a confiança da leitura. */
    REVISADA,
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
    val idioma: String = "",
    val sku: String = "",
    /** Por que não foi identificada/aprovada e o que fazer (null se aprovada). */
    val sugestao: SugestaoReconhecimento? = null,
)

data class InventoryBatchSection(
    val batchId: String,
    val nomeLote: String,
    val itens: List<InventoryCardListItem>,
)

/** Abas do inventário por situação do reconhecimento, na ordem mostrada (Todas abre por padrão). */
enum class InventoryTab(val label: String) {
    TODAS("Todas"),
    REVISAR("Revisar"),
    PRONTAS("Prontas"),
    NAO_IDENTIFICADAS("Não identificadas"),
}

enum class InventoryGrouping(val label: String) {
    LOTE("Lote"),
    COLECAO("Coleção"),
    IDIOMA("Idioma"),
    NENHUM("Sem grupo"),
}

data class InventoryFilters(
    val tab: InventoryTab = InventoryTab.TODAS,
    val busca: String = "",
    val idioma: String? = null,
    val colecao: String? = null,
    val agrupamento: InventoryGrouping = InventoryGrouping.LOTE,
)

data class InventoryUiState(
    val carregando: Boolean = true,
    val secoes: List<InventoryBatchSection> = emptyList(),
    val totalCartas: Int = 0,
    val totalPendentesRevisao: Int = 0,
    val contagemPorAba: Map<InventoryTab, Int> = emptyMap(),
    val filtros: InventoryFilters = InventoryFilters(),
    val idiomasDisponiveis: List<String> = emptyList(),
    val colecoesDisponiveis: List<String> = emptyList(),
    /** Modo de seleção ligado (checkboxes visíveis). */
    val selecionando: Boolean = false,
    val selecionados: Set<String> = emptySet(),
    /** Ids visíveis com os filtros atuais (para "selecionar todas"). */
    val idsVisiveis: List<String> = emptyList(),
    val processando: Boolean = false,
    val mensagemVazia: String = "Nenhuma carta registrada ainda. Capture ou importe imagens para começar.",
    /** Aba "Não identificadas": sugestões agrupadas pelo motivo, com quantas cartas cada. */
    val resumoMotivos: List<Pair<SugestaoReconhecimento, Int>> = emptyList(),
)

data class CardDetailUiState(
    val carregando: Boolean = true,
    val itemId: String = "",
    val imagemUri: String? = null,
    val nome: String = "",
    /** Nome impresso em japonês/chinês (o [nome] é sempre em letras latinas). */
    val nomeOriginal: String? = null,
    val colecao: String = "",
    val numero: String = "",
    val raridade: String = "",
    val idioma: String = "Português",
    val condicao: String = "NM",
    val quantidade: String = "1",
    val sku: String = "",
    val preco: String = "",
    /** O preço atual veio do MYP Cards (botão "Atualizar preço" ou atualização em lote). */
    val precoDoMercado: Boolean = false,
    /** Coleção, sigla e numeração completa pelo catálogo (null se a carta não está nele). */
    val identidade: CardIdentity? = null,
    /** De onde vieram os dados da carta (cache local, TCGdex, PokéWallet). */
    val fonteDados: String? = null,
    val confianca: Int = 0,
    val reviewStatus: ReviewStatus = ReviewStatus.NEEDS_REVIEW,
    val sugestao: SugestaoReconhecimento? = null,
    val podeSalvar: Boolean = false,
    val podeExcluir: Boolean = false,
    /** A foto existe no aparelho (pode ser reprocessada). */
    val temFoto: Boolean = false,
    val reprocessando: Boolean = false,
    /** Coleção escolhida na lista de sugestões (null = texto livre). */
    val colecaoId: String? = null,
    val sugestoesColecao: List<SetSuggestion> = emptyList(),
    /** Mais de uma carta com o número digitado: o usuário escolhe. */
    val opcoesCarta: List<CardMatch> = emptyList(),
    /** Carta do catálogo aplicada nesta edição (ainda não salva). */
    val cartaCatalogo: CardMatch? = null,
    val substituicao: SubstituicaoPendente? = null,
    val buscandoCarta: Boolean = false,
    val avisoBusca: String? = null,
)

data class QuickReviewUiState(
    val carregando: Boolean = true,
    /** Itens ainda pendentes nesta sessão, na ordem do carrossel. */
    val fila: List<InventoryCardListItem> = emptyList(),
    /** Posição do item atual dentro de [fila] (página do carrossel). */
    val posicaoFila: Int = 0,
    val itemAtual: InventoryCardListItem? = null,
    val candidatos: List<CandidatoRapidoUi> = emptyList(),
    val indiceAtual: Int = 0,
    val total: Int = 0,
    val confirmados: Int = 0,
    val pulados: Int = 0,
    val excluidos: Int = 0,
    val reprocessados: Int = 0,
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
