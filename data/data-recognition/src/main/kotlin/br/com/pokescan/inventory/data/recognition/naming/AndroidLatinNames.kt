package br.com.pokescan.inventory.data.recognition.naming

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import android.util.Log
import br.com.pokescan.inventory.domain.inventory.naming.HanTransliterator
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameData
import br.com.pokescan.inventory.domain.inventory.naming.LatinNameResolver

/** Fábrica do [LatinNameResolver] do app: dicionário do asset + ICU do Android para ideogramas. */
object AndroidLatinNames {
    const val ASSET = "latin_names.tsv"
    private const val TAG = "PokeScanNames"

    fun resolver(context: Context): LatinNameResolver {
        val app = context.applicationContext
        return LatinNameResolver(dataProvider = { load(app) }, han = IcuHanTransliterator)
    }

    private fun load(context: Context): LatinNameData = runCatching {
        context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { LatinNameData.parse(it) }
    }.getOrElse {
        Log.w(TAG, "Falha ao carregar $ASSET: ${it.javaClass.simpleName}")
        LatinNameData.EMPTY
    }
}

/**
 * Ideogramas → pinyin sem acentos pelo ICU do Android (`Han-Latin`, Android 10+). Em japonês a
 * leitura sai em mandarim: é só o último recurso, depois dos dicionários.
 */
object IcuHanTransliterator : HanTransliterator {
    private val transliterator: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            null
        } else {
            runCatching { Transliterator.getInstance("Han-Latin; Latin-ASCII") }.getOrNull()
        }
    }

    override fun toLatin(text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return transliterator?.transliterate(text)
    }
}
