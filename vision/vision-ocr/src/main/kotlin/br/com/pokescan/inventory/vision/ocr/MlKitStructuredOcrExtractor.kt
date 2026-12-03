package br.com.pokescan.inventory.vision.ocr

import android.graphics.BitmapFactory
import br.com.pokescan.inventory.domain.recognition.CardTextParser
import br.com.pokescan.inventory.domain.recognition.OcrExtractor
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.OcrLine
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

        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()

        // Tasks.await bloqueia: por isso extract() roda em Dispatchers.IO.
        val result = try {
            Tasks.await(recognizer.process(input))
        } catch (e: Exception) {
            null
        } finally {
            bitmap.recycle()
        } ?: return OcrFields()

        // Linhas com posição normalizada na carta recortada: o parser usa as regiões
        // (rodapé com sigla/idioma/número, topo com nome e PS/HP).
        val lines = result.textBlocks.flatMap { block -> block.lines }.mapNotNull { line ->
            val box = line.boundingBox ?: return@mapNotNull null
            OcrLine(
                text = line.text,
                centerX = box.exactCenterX() / width,
                centerY = box.exactCenterY() / height,
                height = box.height() / height,
            )
        }
        return if (lines.isNotEmpty()) CardTextParser.parse(lines) else CardTextParser.parseText(result.text)
    }
}
