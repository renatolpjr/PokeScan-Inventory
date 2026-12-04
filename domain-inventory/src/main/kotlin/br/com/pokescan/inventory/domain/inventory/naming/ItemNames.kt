package br.com.pokescan.inventory.domain.inventory.naming

import br.com.pokescan.inventory.core.model.ScannedCardItem

/**
 * Regra do nome dos itens do inventário: `name` sempre em letras latinas; o nome impresso em
 * ideogramas/kana vai para `originalName`. Aplicada pelo repositório a cada gravação, então
 * reconhecimento, revisão, edição manual e backfill seguem a mesma regra.
 */
object ItemNames {

    /**
     * @param catalogName nome da carta [ScannedCardItem.tcgdexId] no catálogo (null = fora do catálogo)
     * @param catalogLatinName `catalog_cards.latinName` dessa carta
     */
    fun normalize(
        item: ScannedCardItem,
        catalogName: String?,
        catalogLatinName: String?,
        resolver: LatinNameResolver,
    ): ScannedCardItem {
        val typed = item.name.trim()
        val catalogOriginal = catalogName?.trim()?.takeIf { LatinScript.needsLatin(it) }
        return if (LatinScript.needsLatin(typed)) {
            val sameAsCatalog = catalogOriginal != null && LatinNameData.key(catalogOriginal) == LatinNameData.key(typed)
            val latin = catalogLatinName?.takeIf { sameAsCatalog && it.isNotBlank() }
                ?: resolver.resolve(typed)?.value
                ?: typed
            item.copy(name = latin, originalName = typed)
        } else {
            // Nome já latino (do catálogo ou digitado): o original é o impresso na carta do catálogo.
            val original = catalogOriginal
                ?: item.originalName?.takeIf { catalogName == null && LatinScript.needsLatin(it) }
            item.copy(name = typed.ifEmpty { item.name }, originalName = original)
        }
    }
}
