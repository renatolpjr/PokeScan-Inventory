package br.com.pokescan.inventory.data.catalog

class PrintedCodeResolver(
    private val mapping: Map<String, String> = defaultMapping(),
) {

    fun resolve(printedCode: String?): String? {
        if (printedCode.isNullOrBlank()) return null
        val normalized = normalize(printedCode)
        return mapping[normalized]
    }

    private fun normalize(raw: String): String {
        return raw.uppercase()
            .replace("0", "O")
            .replace("1", "I")
            .replace("5", "S")
            .replace(" ", "")
            .replace("-", "")
            .replace("_", "")
            .filter { it.isLetterOrDigit() }
    }

    companion object {
        fun defaultMapping(): Map<String, String> = mapOf(
            "SVI" to "sv01",
            "PAL" to "sv02",
            "OBF" to "sv03",
            "MEW" to "sv03.5",
            "SVP" to "svp",
            "PAR" to "sv04",
            "PAF" to "sv04.5",
            "TEF" to "sv05",
            "TWM" to "sv06",
            "SFA" to "sv06.5",
            "SCR" to "sv07",
            "SSP" to "sv08",
            "PRE" to "sv08.5",
            "JTG" to "sv09",
            "DRI" to "sv10",
        )
    }
}
