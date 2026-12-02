package br.com.pokescan.inventory.vision.ocr

import android.graphics.BitmapFactory
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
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

    override suspend fun extract(image: CroppedCardImage, language: String): OcrFields =
        withContext(Dispatchers.IO) { extractBlocking(image, language) }

    override fun close() {
        latinRecognizer.close()
        japaneseRecognizer.close()
    }

    private fun extractBlocking(image: CroppedCardImage, language: String): OcrFields {
        val bitmap = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
            ?: return OcrFields()
        val input = InputImage.fromBitmap(bitmap, 0)
        val recognizer = if (language.startsWith("ja", ignoreCase = true)) japaneseRecognizer else latinRecognizer

        // Tasks.await bloqueia: por isso extract() roda em Dispatchers.IO.
        val text = try {
            Tasks.await(recognizer.process(input)).text.orEmpty()
        } catch (e: Exception) {
            ""
        } finally {
            bitmap.recycle()
        }

        val normalized = text.replace("\n", " ")
        val setCode = SET_CODE.find(normalized)?.groupValues?.get(1)?.uppercase()
        val numberBlock = NUMBER_BLOCK.find(normalized)?.groupValues?.get(1)
        val name = NAME_LINE.find(normalized)?.groupValues?.get(1)?.trim()
        val hp = HP_PATTERN.find(normalized)?.groupValues?.get(1)

        val cardNumber = numberBlock?.substringBefore('/')?.trim()
        val cardTotal = numberBlock?.substringAfter('/', missingDelimiterValue = "")?.ifBlank { null }

        return OcrFields(
            setCode = setCode,
            cardNumber = cardNumber,
            cardTotal = cardTotal,
            cardName = name,
            hp = hp,
        )
    }

    private companion object {
        val SET_CODE = Regex("\\b([A-Z]{3,4})\\s*[- ]?\\d{0,3}\\b")
        val NUMBER_BLOCK = Regex("\\b([A-Z]{0,3}\\s*\\d{1,3}\\s*/\\s*[A-Z0-9]{2,4})\\b")
        val HP_PATTERN = Regex("\\b(\\d{2,3})\\s*HP\\b", RegexOption.IGNORE_CASE)
        val NAME_LINE = Regex("\\b([A-Za-zÀ-ÿ0-9'\\- ]{3,40})\\s+\\d{2,3}\\s*HP\\b")
    }
}
