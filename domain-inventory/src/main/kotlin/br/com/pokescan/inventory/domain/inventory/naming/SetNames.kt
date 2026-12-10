package br.com.pokescan.inventory.domain.inventory.naming

/**
 * Nome da coleção sempre em letras latinas (mesma regra do nome da carta, [ItemNames]). O
 * catálogo `ja`/`zh-tw` da TCGdex dá o nome impresso ("サイバージャッジ"); o item do inventário, a
 * tela e o CSV usam o nome em inglês da mesma coleção ("Cyber Judge").
 *
 * Ordem: nome já latino → nome oficial em inglês pelo id da coleção na TCGdex (`SV5M`, que é a sigla
 * impressa no rodapé japonês; as coleções chinesas da TCGdex usam os mesmos ids) → romanização
 * ([LatinNameResolver], aproximada) → o próprio nome.
 *
 * O nome impresso continua no catálogo (`catalog_sets.name`): não precisa ser guardado no item.
 */
object SetNames {

    /**
     * @param setId id da coleção no catálogo (null = desconhecida)
     * @param name nome da coleção como veio do catálogo ou do item
     */
    fun latin(setId: String?, name: String?, resolver: LatinNameResolver? = null): String? {
        val nome = name?.trim()
        if (nome.isNullOrEmpty()) return name
        if (!LatinScript.needsLatin(nome)) return nome
        return englishName(setId)
            ?: byJapaneseName[LatinNameData.key(LatinScript.normalize(nome))]
            ?: resolver?.resolve(nome)?.value
            ?: nome
    }

    /** Nome em inglês de uma coleção japonesa/chinesa pelo id (`SV5M`, `s12a`), ou null. */
    fun englishName(setId: String?): String? {
        val id = setId?.trim().orEmpty()
        if (id.isEmpty()) return null
        return LatinSetNames.englishName(id) ?: ENGLISH[id] ?: byUpperId[id.uppercase()]
    }

    /** Ids das coleções cujo nome em inglês contém [query] ("cyber" → SV5M), para o autocomplete. */
    fun idsMatching(query: String): List<String> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        // Os dois mapas podem trazer o mesmo id com caixa diferente (SV5M × sv5m): um id só, com a
        // grafia de ENGLISH quando existir.
        val porId = LinkedHashMap<String, Pair<String, String>>()
        (LatinSetNames.allEnglish().asSequence() + ENGLISH.asSequence()).forEach { (id, nome) ->
            porId[id.uppercase()] = id to nome
        }
        return porId.values.filter { it.second.contains(q, ignoreCase = true) }.map { it.first }
    }

    private val byUpperId: Map<String, String> by lazy { ENGLISH.mapKeys { it.key.uppercase() } }

    /** Nomes japoneses mais comuns (sem o id): itens antigos que só têm o nome gravado. */
    private val byJapaneseName: Map<String, String> by lazy {
        JAPANESE.mapNotNull { (id, ja) -> ENGLISH[id]?.let { LatinNameData.key(LatinScript.normalize(ja)) to it } }.toMap()
    }

    /**
     * Coleções japonesas (ids da TCGdex `ja`) → nome oficial em inglês (o que a Pokémon usa fora do
     * Japão para a coleção japonesa). Coleções fora da lista caem na romanização.
     */
    private val ENGLISH: Map<String, String> = mapOf(
        // Mega Evolução (2025–)
        "M1L" to "Mega Brave",
        "M1S" to "Mega Symphonia",
        "M2" to "Inferno X",
        "M2a" to "MEGA Dream ex",
        "M3" to "Munikis Zero",
        "M4" to "Ninja Spinner",
        "M5" to "Abyss Eye",
        "M6" to "Storm Emeralda",
        "M6a" to "30th Celebration",
        "M-P" to "MEGA Promo Cards",
        "MBG" to "Starter Set MEGA Mega Gengar ex",
        "MC" to "Start Deck 100 Battle Collection",
        "MF" to "30th Celebration Premium Deck Set Espeon & Umbreon",
        // Scarlet & Violet
        "SV1S" to "Scarlet ex",
        "SV1V" to "Violet ex",
        "SV1a" to "Triplet Beat",
        "SV2P" to "Snow Hazard",
        "SV2D" to "Clay Burst",
        "SV2a" to "Pokémon Card 151",
        "SV3" to "Ruler of the Black Flame",
        "SV3a" to "Raging Surf",
        "SV4K" to "Ancient Roar",
        "SV4M" to "Future Flash",
        "SV4a" to "Shiny Treasure ex",
        "SV5K" to "Wild Force",
        "SV5M" to "Cyber Judge",
        "SV5a" to "Crimson Haze",
        "SV6" to "Mask of Change",
        "SV6a" to "Night Wanderer",
        "SV7" to "Stellar Miracle",
        "SV7a" to "Paradise Dragona",
        "SV8" to "Super Electric Breaker",
        "SV8a" to "Terastal Festival ex",
        "SV9" to "Battle Partners",
        "SV9a" to "Heat Wave Arena",
        "SV10" to "Glory of Team Rocket",
        "SV11B" to "Black Bolt",
        "SV11W" to "White Flare",
        "SV-P" to "Scarlet & Violet Promo Cards",
        "SVK" to "Deck Build Box Stellar Miracle",
        "SVLS" to "Starter Set Stellar Tera Type Ceruledge ex",
        "SVLN" to "Starter Set Stellar Tera Type Sylveon ex",
        "WCS23" to "World Championships 2023 Yokohama Deck Pikachu",
        // Sword & Shield
        "S1W" to "Sword",
        "S1H" to "Shield",
        "S1a" to "VMAX Rising",
        "S2" to "Rebellion Crash",
        "S2a" to "Explosive Walker",
        "S3" to "Infinity Zone",
        "S3a" to "Legendary Heartbeat",
        "S4" to "Amazing Volt Tackle",
        "S4a" to "Shiny Star V",
        "S5I" to "Single Strike Master",
        "S5R" to "Rapid Strike Master",
        "S5a" to "Matchless Fighters",
        "S6H" to "Silver Lance",
        "S6K" to "Jet-Black Spirit",
        "S6a" to "Eevee Heroes",
        "S7D" to "Skyscraping Perfection",
        "S7R" to "Blue Sky Stream",
        "S8" to "Fusion Arts",
        "S8a" to "25th Anniversary Collection",
        "S8b" to "VMAX Climax",
        "S9" to "Star Birth",
        "S9a" to "Battle Region",
        "S10D" to "Time Gazer",
        "S10P" to "Space Juggler",
        "S10a" to "Dark Phantasma",
        "S10b" to "Pokémon GO",
        "S11" to "Lost Abyss",
        "S11a" to "Incandescent Arcana",
        "S12" to "Paradigm Trigger",
        "S12a" to "VSTAR Universe",
        // Sun & Moon
        "SM0" to "Pikachu's New Friends",
        "SM1S" to "Collection Sun",
        "SM1M" to "Collection Moon",
        "SM1+" to "Sun & Moon",
        "SM1p" to "Sun & Moon",
        "SM2K" to "Islands Await You",
        "SM2L" to "Alolan Moonlight",
        "sm2+" to "Facing a New Trial",
        "SM2p" to "Facing a New Trial",
        "SM3H" to "To Have Seen the Battle Rainbow",
        "SM3N" to "Darkness that Consumes Light",
        "SM3p" to "Shining Legends",
        "SM4A" to "Ultradimensional Beasts",
        "SM4S" to "Awakened Heroes",
        "SM4+" to "GX Battle Boost",
        "SM4p" to "GX Battle Boost",
        "SM5M" to "Ultra Moon",
        "SM5S" to "Ultra Sun",
        "SM5+" to "Ultra Force",
        "SM5p" to "Ultra Force",
        "SM6" to "Forbidden Light",
        "SM6a" to "Dragon Storm",
        "SM6b" to "Champion Road",
        "SM7" to "Sky-Splitting Charisma",
        "SM7a" to "Thunderclap Spark",
        "SM7b" to "Fairy Rise",
        "SM8" to "Super-Burst Impact",
        "SM8a" to "Dark Order",
        "SM8b" to "GX Ultra Shiny",
        "SM9" to "Tag Bolt",
        "SM9a" to "Night Unison",
        "SM9b" to "Full Metal Wall",
        "SM10" to "Double Blaze",
        "SM10a" to "GG End",
        "SM10b" to "Sky Legends",
        "SMP2" to "Detective Pikachu",
        "SM11" to "Miracle Twin",
        "SM11a" to "Remix Bout",
        "SM11b" to "Dream League",
        "SM12" to "Alter Genesis",
        "SM12a" to "Tag All Stars",
        // XY
        "XY1a" to "Collection X",
        "XY1b" to "Collection Y",
        "XY2" to "Wild Blaze",
        "XY3" to "Rising Fist",
        "XY4" to "Phantom Gate",
        "XY5a" to "Gaia Volcano",
        "XY5b" to "Tidal Storm",
        "XY6" to "Emerald Break",
        "XY7" to "Bandit Ring",
        "XY8a" to "Blue Shock",
        "XY8b" to "Red Flash",
        "XY9" to "Rage of the Broken Heavens",
        "XY10" to "Awakening Psychic King",
        "XY11a" to "Fever-Burst Fighter",
        "XY11b" to "Cruel Traitor",
        "CP1" to "Magma Gang vs Aqua Gang: Double Crisis",
        "CP2" to "Legendary Shine Collection",
        "CP3" to "PokéKyun Collection",
        "CP4" to "Premium Champion Pack",
        "CP6" to "20th Anniversary",
        "EBB" to "EX Battle Boost",
        // Black & White
        "BW1a" to "Black Collection",
        "BW1b" to "White Collection",
        "BW2" to "Red Collection",
        "BW3a" to "Psycho Drive",
        "BW3b" to "Hail Blizzard",
        "BW4" to "Dark Rush",
        "BW5a" to "Dragon Blast",
        "BW5b" to "Dragon Blade",
        "BW6a" to "Freeze Bolt",
        "BW6b" to "Cold Flare",
        "BW7" to "Plasma Gale",
        "BW8a" to "Spiral Force",
        "BW8b" to "Thunder Knuckle",
        "BW9" to "Megalo Cannon",
        "DS" to "Dragon Selection",
        "SC" to "Shiny Collection",
    )

    /** Nome japonês das coleções mais usadas (itens gravados sem o id da coleção). */
    private val JAPANESE: Map<String, String> = mapOf(
        "M1L" to "メガブレイブ",
        "M1S" to "メガシンフォニア",
        "M2" to "インフェルノX",
        "M2a" to "MEGAドリームex",
        "M3" to "ムニキスゼロ",
        "M4" to "ニンジャスピナー",
        "M5" to "アビスアイ",
        "M6" to "ストームエメラルダ",
        "SV1S" to "スカーレットex",
        "SV1V" to "バイオレットex",
        "SV1a" to "トリプレットビート",
        "SV2P" to "スノーハザード",
        "SV2D" to "クレイバースト",
        "SV2a" to "ポケモンカード151",
        "SV3" to "黒炎の支配者",
        "SV3a" to "レイジングサーフ",
        "SV4K" to "古代の咆哮",
        "SV4M" to "未来の一閃",
        "SV4a" to "シャイニートレジャーex",
        "SV5K" to "ワイルドフォース",
        "SV5M" to "サイバージャッジ",
        "SV5a" to "クリムゾンヘイズ",
        "SV6" to "変幻の仮面",
        "SV6a" to "ナイトワンダラー",
        "SV7" to "ステラミラクル",
        "SV7a" to "楽園ドラゴーナ",
        "SV8" to "超電ブレイカー",
        "SV8a" to "テラスタルフェスex",
        "SV9" to "バトルパートナーズ",
        "SV9a" to "熱風のアリーナ",
        "SV10" to "ロケット団の栄光",
        "SV11B" to "ブラックボルト",
        "SV11W" to "ホワイトフレア",
        "S12a" to "VSTARユニバース",
        "S11a" to "白熱のアルカナ",
        "S11" to "ロストアビス",
        "S10a" to "ダークファンタズマ",
        "S8b" to "VMAXクライマックス",
        "S6a" to "イーブイヒーローズ",
        "S4a" to "シャイニースターV",
    )
}
