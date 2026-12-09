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

    /**
     * Nome mostrado e exportado: "Excadrill (079/071)" — nome + numeração completa do item.
     * Sem número, só o nome; sem nome, só a numeração. Se o nome já termina com a numeração
     * (digitada à mão), não repete. O banco guarda só o nome (o reconhecimento e a busca do MYP
     * comparam nomes, e o campo Nome do detalhe continua só o nome).
     */
    /**
     * O nome sem a numeração no fim ("Excadrill (079/071)" → "Excadrill"): o que vai para o banco
     * quando a numeração foi digitada no campo Nome. Só tira o número do item ou um "(NNN/NNN)";
     * outros parênteses ("Charizard ex (151)") ficam.
     */
    fun nameWithoutNumber(name: String, cardNumber: String?): String {
        val nome = name.trim()
        val numero = cardNumber?.trim().orEmpty()
        if (numero.isNotEmpty() && nome.endsWith("($numero)")) {
            return nome.removeSuffix("($numero)").trimEnd().ifEmpty { nome }
        }
        return nome.replace(NUMERACAO_NO_FIM, "").ifEmpty { nome }
    }

    private val NUMERACAO_NO_FIM = Regex("""\s*\(\s*[A-Za-z]{0,3}\d{1,4}\s*/\s*[A-Za-z]{0,3}\d{1,4}\s*\)$""")

    fun displayName(name: String?, cardNumber: String?): String {
        val nome = name?.trim().orEmpty()
        val numero = cardNumber?.trim().orEmpty()
        if (numero.isEmpty()) return nome
        if (nome.isEmpty()) return "($numero)"
        if (nome.endsWith("($numero)")) return nome
        return "$nome ($numero)"
    }
}
