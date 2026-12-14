package br.com.pokescan.inventory.vision.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import br.com.pokescan.inventory.domain.recognition.CardTextParser
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.domain.recognition.ScriptDetector
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.OcrLine
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconhecedores do ML Kit são caros (modelo nativo): criados uma vez e reutilizados
 * pela instância singleton; [close] libera os recursos nativos.
 */
@Singleton
class MlKitStructuredOcrExtractor @Inject constructor() : OcrExtractor, Closeable {

    private val latinRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val japaneseRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }

    /**
     * Chinês (simplificado e tradicional), via Google Play Services: ~260 KB no APK em vez de ~4 MB
     * por ABI. Até o modelo ser baixado o ML Kit devolve erro e fica valendo a leitura do japonês.
     */
    private val chineseRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    @Volatile
    private var chineseUsed = false

    override suspend fun extract(image: CroppedCardImage, language: String): OcrFields =
        withContext(Dispatchers.IO) { extractBlocking(image, language) }

    /** Rodapé: texto latino (sigla, idioma, número) numa faixa pequena; uma só leitura. */
    override suspend fun extractFooter(image: CroppedCardImage, language: String): OcrFields =
        withContext(Dispatchers.IO) {
            val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
                ?: return@withContext OcrFields(ocrError = "BitmapFactory: região do rodapé não decodificou")
            try {
                recognize(
                    bitmap,
                    if (language.startsWith("ja", ignoreCase = true)) japaneseRecognizer else latinRecognizer,
                    region = Region.FOOTER,
                )
            } finally {
                bitmap.recycle()
            }
        }

    /**
     * Faixa do nome (topo da carta, ampliada): japonês/chinês leem kana e ideogramas (e também
     * letras latinas); os outros idiomas usam o reconhecedor latino.
     */
    override suspend fun extractName(image: CroppedCardImage, language: String): OcrFields =
        withContext(Dispatchers.IO) {
            val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
                ?: return@withContext OcrFields(ocrError = "BitmapFactory: região do nome não decodificou")
            try {
                val cjk = language.startsWith("ja", ignoreCase = true) || language.startsWith("zh", ignoreCase = true)
                recognize(bitmap, if (cjk) japaneseRecognizer else latinRecognizer, region = Region.NAME)
            } finally {
                bitmap.recycle()
            }
        }

    override fun close() {
        latinRecognizer.close()
        japaneseRecognizer.close()
        if (chineseUsed) chineseRecognizer.close()
    }

    private fun extractBlocking(image: CroppedCardImage, language: String): OcrFields {
        val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
            ?: return OcrFields(ocrError = "BitmapFactory: recorte não decodificou")
        try {
            val best = readLatinOrJapanese(bitmap, language)
            // Ideogramas sem kana (carta chinesa) ou catálogo chinês: o reconhecedor chinês lê os
            // hanzi que o japonês erra (nome e textos) e também o rodapé latino.
            if (best.detectedScript != "zh" && !language.startsWith("zh", ignoreCase = true)) return best
            chineseUsed = true
            val chinese = recognize(bitmap, chineseRecognizer)
            if (chinese.ocrError != null) {
                Log.i(TAG, "Reconhecedor chinês indisponível (modelo ainda não baixado?): ${chinese.ocrError}")
                return best
            }
            return if (chinese.strength >= best.strength) {
                chinese.copy(detectedScript = chinese.detectedScript ?: best.detectedScript)
            } else {
                best
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun readLatinOrJapanese(bitmap: Bitmap, language: String): OcrFields {
        val japaneseFirst = language.startsWith("ja", ignoreCase = true)
        val first = recognize(bitmap, if (japaneseFirst) japaneseRecognizer else latinRecognizer)
        // Leitura fraca no latino: a carta pode ser japonesa/chinesa (o reconhecedor latino não
        // lê ideogramas). O japonês lê kana, kanji/hanzi e também o texto latino do rodapé.
        // Também sem idioma no rodapé: cartas chinesas trazem só "246/208 SAR", o latino lê o
        // número e a leitura não parece fraca, mas só o japonês revela que a escrita é chinesa.
        if (japaneseFirst || (!first.isWeak && first.languageCode != null)) return first
        val second = recognize(bitmap, japaneseRecognizer)
        return when {
            second.strength > first.strength -> second
            // Mantém a leitura latina, mas registra a escrita CJK que só o japonês enxergou.
            else -> first.copy(detectedScript = first.detectedScript ?: second.detectedScript)
        }
    }

    private fun recognize(bitmap: Bitmap, recognizer: TextRecognizer, region: Region = Region.CARD): OcrFields {
        // Tasks.await bloqueia: por isso extract() roda em Dispatchers.IO.
        val result = try {
            Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        } catch (e: Exception) {
            // Antes era engolida: o log não diferenciava "OCR falhou" de "não havia texto".
            Log.w(TAG, "ML Kit falhou no OCR", e)
            return OcrFields(ocrError = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(MAX_ERROR_LENGTH)}")
        }

        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        // Linhas com posição normalizada na carta recortada: o parser usa as regiões
        // (rodapé com sigla/idioma/número, topo com nome e PS/HP).
        val lines = result.textBlocks.flatMap { block -> block.lines }.mapNotNull { line ->
            val box = line.boundingBox ?: return@mapNotNull null
            OcrLine(
                text = line.text,
                centerX = box.exactCenterX() / width,
                centerY = box.exactCenterY() / height,
                height = box.height() / height,
                width = box.width() / width,
            )
        }
        val parsed = when {
            lines.isEmpty() -> CardTextParser.parseText(result.text)
            // Faixa recortada do rodapé: todas as linhas são rodapé, qualquer que seja a posição.
            region == Region.FOOTER -> CardTextParser.parseFooterRegion(lines)
            // Faixa recortada do nome: todas as linhas são do topo da carta.
            region == Region.NAME -> CardTextParser.parseNameRegion(lines)
            else -> CardTextParser.parse(lines)
        }
        return parsed.copy(
            lineCount = lines.size,
            charCount = result.text.count { !it.isWhitespace() },
            detectedScript = ScriptDetector.detect(result.text),
            lines = lines,
        )
    }

    /** Região lida: a carta inteira ou uma faixa recortada (ROI). */
    private enum class Region { CARD, FOOTER, NAME }

    private companion object {
        const val TAG = "PokeScanOcr"
        const val MAX_ERROR_LENGTH = 120
    }
}
