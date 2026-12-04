package br.com.pokescan.inventory.domain.inventory.naming

/** De onde veio o nome latino (do mais confiável ao aproximado). */
enum class LatinNameSource {
    /** Nome de carta conhecido em inglês (itens: Nest Ball, Rare Candy...). */
    DICIONARIO,

    /** Pokémon: espécie em inglês + formas/donos/sufixos ("Team Rocket's Mewtwo ex"). */
    POKEMON,

    /** Energia básica ("Basic Fire Energy"). */
    ENERGIA,

    /** A mesma carta no TCG indonésio (Treinadores traduzidos, em letras latinas). */
    TCG_INDONESIO,

    /** Romanização (romaji/pinyin): último recurso, aproximada. */
    ROMANIZACAO,
}

data class LatinName(val value: String, val source: LatinNameSource)

/**
 * Nome em letras latinas para cartas japonesas e chinesas (o nome em ideogramas fica guardado à
 * parte). Ordem: dicionário de cartas → Pokémon (espécie + formas) → Energia básica → nome da
 * mesma carta no TCG indonésio → romanização.
 *
 * Os nomes de Pokémon saem em inglês, como no TCG brasileiro ("Charizard ex", "Hisuian Zoroark
 * VSTAR", "Team Rocket's Mewtwo ex").
 */
class LatinNameResolver(
    dataProvider: () -> LatinNameData,
    private val han: HanTransliterator? = null,
) {
    constructor(data: LatinNameData, han: HanTransliterator? = null) : this({ data }, han)

    /** Carregado no primeiro uso (o asset tem ~1 MB de texto; nunca na thread principal). */
    private val data: LatinNameData by lazy(dataProvider)

    /** null quando o nome já está em letras latinas (ou é vazio). */
    fun resolve(name: String?): LatinName? {
        if (name.isNullOrBlank() || !LatinScript.needsLatin(name)) return null
        val text = LatinScript.normalize(name)
        val key = LatinNameData.key(text)

        data.cardsEnglish[key]?.let { return LatinName(it, LatinNameSource.DICIONARIO) }
        basicEnergy(key)?.let { return LatinName(it, LatinNameSource.ENERGIA) }
        pokemon(text)?.let { return LatinName(it, LatinNameSource.POKEMON) }
        data.cardsLocal[key]?.let { return LatinName(it, LatinNameSource.TCG_INDONESIO) }
        return LatinName(romanize(text), LatinNameSource.ROMANIZACAO)
    }

    /** Nome latino ou, se já for latino, o próprio nome. */
    fun latinOrSelf(name: String): String = resolve(name)?.value ?: name

    // ---------------------------------------------------------------- Pokémon

    /** "ピカチュウ&ゼクロムGX" → "Pikachu & Zekrom GX"; cada parte precisa ser um Pokémon. */
    internal fun pokemon(text: String): String? {
        val parts = text.split('&').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1) {
            val names = parts.map { composePokemon(it, allowOwner = false) ?: return null }
            return names.joinToString(" & ")
        }
        return composePokemon(text, allowOwner = true)
    }

    private fun composePokemon(text: String, allowOwner: Boolean): String? {
        val s = text.trim()
        if (s.isEmpty()) return null
        speciesWithTail(s)?.let { return it }

        // Formas e variações antes da espécie: "メガ", "ヒスイ", "かがやく", "超級"...
        for ((prefix, english) in PREFIXES) {
            if (s.startsWith(prefix) && s.length > prefix.length) {
                val rest = composePokemon(s.substring(prefix.length).trimStart(' ', '・', '的'), allowOwner = false)
                if (rest != null) return "$english $rest"
            }
        }
        // Dono: "ロケット団のミュウツーex", "火箭隊的超夢ex".
        if (allowOwner) {
            for (marker in OWNER_MARKERS) {
                val at = s.indexOf(marker)
                if (at <= 0 || at >= s.length - 1) continue
                val ownerText = s.substring(0, at).trim()
                val rest = composePokemon(s.substring(at + 1), allowOwner = false) ?: continue
                val owner = OWNERS[LatinNameData.key(ownerText)] ?: romanize(ownerText)
                return "${possessive(owner)} $rest"
            }
        }
        return null
    }

    /** Espécie (o nome mais longo que é começo do texto) + sufixo em letras latinas ("ex", "VMAX"). */
    private fun speciesWithTail(s: String): String? {
        val compact = LatinNameData.key(s)
        for (end in compact.length downTo 1) {
            val english = data.species[compact.substring(0, end)] ?: continue
            var tail = compact.substring(end)
            // Forma escrita depois da espécie: "オーガポン いしずえのめんex" → "Cornerstone Mask Ogerpon ex".
            val form = FORMS_AFTER_SPECIES.firstOrNull { (word, _) -> tail.startsWith(word) }
            if (form != null) tail = tail.removePrefix(form.first)
            if (tail.isNotEmpty() && !TAIL.matches(tail)) return null
            return listOfNotNull(form?.second, english, formatTail(tail)).filter { it.isNotEmpty() }.joinToString(" ")
        }
        return null
    }

    /** "Xex" → "X ex"; "VMAX", "GX", "LV.X", "◇" ficam como estão. */
    private fun formatTail(tail: String): String {
        val t = tail.trim()
        FORM_LETTER.matchEntire(t)?.let { return "${it.groupValues[1]} ${it.groupValues[2]}" }
        return t
    }

    private fun possessive(owner: String): String = if (owner.endsWith("s")) "$owner'" else "$owner's"

    // ---------------------------------------------------------------- Energias

    private fun basicEnergy(key: String): String? {
        val m = BASIC_ENERGY.matchEntire(key) ?: return null
        val type = ENERGY_TYPES[m.groupValues[1]] ?: return null
        return "Basic $type Energy"
    }

    // ---------------------------------------------------------------- Romanização

    /** Kana → romaji; ideogramas pelo [han] (se houver); cada palavra com inicial maiúscula. */
    internal fun romanize(text: String): String {
        val kana = KanaRomanizer.romanize(LatinScript.normalize(text))
        val latin = if (LatinScript.needsLatin(kana)) han?.toLatin(kana) ?: kana else kana
        return latin
            .replace('・', ' ')
            .split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }
            .ifEmpty { text }
    }

    internal companion object {
        /** Sufixos impressos depois do nome: ex, EX, GX, V, VMAX, VSTAR, BREAK, LV.X, ◇, δ, C, G, 4... */
        val TAIL = Regex("""[A-Za-z0-9.\-+◇δ☆*()]+""")
        val FORM_LETTER = Regex("""([XY])(ex|EX|GX|V|VMAX|VSTAR)""")

        val PREFIXES: List<Pair<String, String>> = listOf(
            // japonês
            "メガ" to "Mega", "ゲンシ" to "Primal", "かがやく" to "Radiant", "ひかる" to "Shining",
            "ダーク" to "Dark", "わるい" to "Dark", "やさしい" to "Light", "ヒスイ" to "Hisuian",
            "ガラル" to "Galarian", "アローラ" to "Alolan", "パルデア" to "Paldean", "オリジン" to "Origin Forme",
            "いちげき" to "Single Strike", "れんげき" to "Rapid Strike", "はくば" to "Ice Rider", "こくば" to "Shadow Rider",
            "ブラック" to "Black", "ホワイト" to "White",
            // chinês (tradicional e simplificado)
            "超級" to "Mega", "超级" to "Mega", "原始" to "Primal", "光輝" to "Radiant", "光辉" to "Radiant",
            "閃耀" to "Shining", "闪耀" to "Shining", "洗翠" to "Hisuian", "伽勒爾" to "Galarian", "伽勒尔" to "Galarian",
            "阿羅拉" to "Alolan", "阿罗拉" to "Alolan", "帕底亞" to "Paldean", "帕底亚" to "Paldean",
            "起源" to "Origin Forme", "一擊" to "Single Strike", "一击" to "Single Strike",
            "連擊" to "Rapid Strike", "连击" to "Rapid Strike",
        )

        /** Formas impressas depois do nome da espécie; em inglês vão antes ("Bloodmoon Ursaluna"). */
        val FORMS_AFTER_SPECIES: List<Pair<String, String>> = listOf(
            "いしずえのめん" to "Cornerstone Mask", "いどのめん" to "Wellspring Mask",
            "かまどのめん" to "Hearthflame Mask", "みどりのめん" to "Teal Mask", "アカツキ" to "Bloodmoon",
            "礎石面具" to "Cornerstone Mask", "础石面具" to "Cornerstone Mask", "水井面具" to "Wellspring Mask",
            "火灶面具" to "Hearthflame Mask", "碧草面具" to "Teal Mask", "赫月" to "Bloodmoon",
        )

        val OWNER_MARKERS = listOf('の', '的')

        /** Donos de Pokémon nas cartas (nomes oficiais em inglês). Desconhecidos são romanizados. */
        val OWNERS: Map<String, String> = mapOf(
            "ロケット団" to "Team Rocket", "ナンジャモ" to "Iono", "リーリエ" to "Lillie", "エリカ" to "Erika",
            "マリィ" to "Marnie", "N" to "N", "ホップ" to "Hop", "スグリ" to "Kieran", "ゼイユ" to "Carmine",
            "シロナ" to "Cynthia", "タケシ" to "Brock", "カスミ" to "Misty", "マチス" to "Lt. Surge",
            "サカキ" to "Giovanni", "ナツメ" to "Sabrina", "カツラ" to "Blaine", "キョウ" to "Koga",
            "ダンデ" to "Leon", "ネズ" to "Piers", "ソニア" to "Sonia", "ペパー" to "Arven", "ネモ" to "Nemona",
            "ボタン" to "Penny", "ヒビキ" to "Ethan", "ダイゴ" to "Steven", "アオギリ" to "Archie",
            "マツブサ" to "Maxie", "グラジオ" to "Gladion", "ハプウ" to "Hapu", "ルザミーネ" to "Lusamine",
            "アクア団" to "Team Aqua", "マグマ団" to "Team Magma", "ギンガ団" to "Team Galactic",
            "プラズマ団" to "Team Plasma", "フレア団" to "Team Flare", "スカル団" to "Team Skull",
            "火箭隊" to "Team Rocket", "火箭队" to "Team Rocket", "奇樹" to "Iono", "奇树" to "Iono",
            "莉莉艾" to "Lillie", "莉佳" to "Erika", "瑪俐" to "Marnie", "玛俐" to "Marnie", "赫普" to "Hop",
            "竹蘭" to "Cynthia", "竹兰" to "Cynthia", "小剛" to "Brock", "小刚" to "Brock", "小霞" to "Misty",
            "坂木" to "Giovanni", "大吾" to "Steven", "派帕" to "Arven", "妮莫" to "Nemona",
        )

        /** "基本炎エネルギー", "基本火能量". */
        val BASIC_ENERGY = Regex("""基本(.+?)(?:エネルギー|能量)""")
        val ENERGY_TYPES: Map<String, String> = mapOf(
            "草" to "Grass", "炎" to "Fire", "火" to "Fire", "水" to "Water", "雷" to "Lightning",
            "超" to "Psychic", "闘" to "Fighting", "鬥" to "Fighting", "斗" to "Fighting", "悪" to "Darkness",
            "惡" to "Darkness", "恶" to "Darkness", "鋼" to "Metal", "钢" to "Metal", "フェアリー" to "Fairy",
            "妖精" to "Fairy",
        )
    }
}
