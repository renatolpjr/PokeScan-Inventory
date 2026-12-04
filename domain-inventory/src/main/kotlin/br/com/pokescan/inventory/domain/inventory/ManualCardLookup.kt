package br.com.pokescan.inventory.domain.inventory

/** Coleção sugerida no campo "Coleção" da edição manual (catálogo local do idioma da carta). */
data class SetSuggestion(
    val id: String,
    val language: String,
    val name: String,
    val printedCode: String?,
    val printedTotal: Int?,
) {
    val fromPokeWallet: Boolean get() = CatalogSources.isPokeWallet(id)

    /** "Caos Ascendente · CRI" */
    val title: String get() = listOfNotNull(name, printedCode?.uppercase()?.takeIf { it.isNotBlank() }).joinToString(" · ")

    /** "pt · TCGdex" */
    val origin: String get() = "$language · ${if (fromPokeWallet) "PokéWallet" else "TCGdex"}"
}

/** Carta do catálogo que corresponde ao número (e à coleção) digitados à mão. */
data class CardMatch(
    val tcgdexId: String,
    val language: String,
    val name: String,
    val setId: String,
    val setName: String?,
    val setCode: String?,
    /** Numeração completa ("036/103"); só o número quando a coleção não tem total impresso. */
    val fullNumber: String,
    val rarity: String?,
    val imageUrl: String?,
    /** Nome impresso em ideogramas/kana quando [name] é a versão latina. */
    val originalName: String? = null,
)

/**
 * Busca do formulário de edição: coleções pelo nome/sigla e a carta pelo número, com a mesma
 * lógica de candidatas do reconhecimento (sigla+número, número+total, coleção+número).
 */
interface ManualCardLookup {
    /** Coleções do idioma cujo nome, sigla ou id contém [query] (a partir de 3 caracteres). */
    suspend fun searchSets(query: String, language: String, limit: Int = 20): List<SetSuggestion>

    /**
     * Cartas com o [number] digitado ("36", "036/103"). [setId] = coleção escolhida na lista;
     * senão [setText] (o que foi digitado em "Coleção": nome ou sigla) ajuda a escolher, e [name]
     * desempata quando só o número não basta.
     * Mais de uma = impressões diferentes ou coleções que o texto não separa: o usuário escolhe.
     */
    suspend fun findCards(
        language: String,
        number: String,
        setId: String? = null,
        setText: String? = null,
        name: String? = null,
    ): List<CardMatch>
}

/** Numeração digitada: "036/103" → ("036", "103"); "36" → ("36", null); "TG05/TG30" → ("TG05", "TG30"). */
object CardNumberInput {
    private val SPLIT = Regex("""^\s*([A-Za-z]{0,4}\d{1,4}[A-Za-z]?)\s*(?:[/|]\s*([A-Za-z]{0,4}\d{1,4}))?\s*$""")

    fun parse(text: String): Pair<String, String?>? {
        val match = SPLIT.find(text) ?: return null
        val number = match.groupValues[1].uppercase()
        val total = match.groupValues[2].takeIf { it.isNotBlank() }?.uppercase()
        return number to total
    }

    /** Só vale buscar quando o número já está completo o bastante (tem um dígito e formato válido). */
    fun isSearchable(text: String): Boolean = parse(text) != null
}
