package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.ReviewStatus

/**
 * Regra única de "precisa revisar", usada pelo selo da carta, pela aba Revisar e pela contagem: o
 * selo "Revisar" só aparece em carta que está na aba Revisar.
 *
 * Confiança não decide sozinha: uma carta aprovada automaticamente (acima do limite de Ajustes,
 * padrão 60%) está pronta mesmo com confiança abaixo de 85%.
 */
object ReviewRules {

    /** Vai para a aba Revisar: o reconhecimento achou a carta, mas não com certeza suficiente. */
    fun precisaRevisar(status: ReviewStatus): Boolean = status == ReviewStatus.NEEDS_REVIEW

    /** Pronta para o CSV: aprovada automaticamente ou conferida pelo usuário. */
    fun pronta(status: ReviewStatus): Boolean =
        status == ReviewStatus.AUTO_APPROVED || status == ReviewStatus.CONFIRMED

    /** Fila da revisão rápida e aviso "N pendentes de revisão": a revisar e as não identificadas. */
    fun pendente(status: ReviewStatus): Boolean =
        precisaRevisar(status) || status == ReviewStatus.UNIDENTIFIED
}
