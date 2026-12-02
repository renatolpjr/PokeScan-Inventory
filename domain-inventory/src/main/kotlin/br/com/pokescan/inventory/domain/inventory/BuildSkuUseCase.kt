package br.com.pokescan.inventory.domain.inventory

import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import javax.inject.Inject

class BuildSkuUseCase @Inject constructor() {
    fun execute(
        tcgdexId: String,
        languageCode: String,
        cardVersion: CardVersion,
        condition: Condition,
        skuManuallyEdited: Boolean,
        currentSku: String?,
    ): String {
        if (skuManuallyEdited && !currentSku.isNullOrBlank()) {
            return currentSku
        }
        val version = VERSION_MAP.getValue(cardVersion)
        return "${tcgdexId}-${languageCode}-${version}-${condition.name}".uppercase()
    }

    private companion object {
        val VERSION_MAP = mapOf(
            CardVersion.NORMAL to "NRM",
            CardVersion.FOIL to "FOI",
            CardVersion.HOLO to "HOL",
            CardVersion.REVERSE_FOIL to "REV",
            CardVersion.FULL_ART to "FAR",
            CardVersion.PROMO to "PRO",
        )
    }
}
