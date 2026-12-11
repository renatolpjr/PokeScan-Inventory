package br.com.pokescan.inventory.domain.recognition

import br.com.pokescan.inventory.domain.recognition.model.CatalogCardCandidate
import br.com.pokescan.inventory.domain.recognition.model.CroppedCardImage
import br.com.pokescan.inventory.domain.recognition.model.FallbackSuggestion
import br.com.pokescan.inventory.domain.recognition.model.OcrFields
import br.com.pokescan.inventory.domain.recognition.model.RecognitionInput
import br.com.pokescan.inventory.domain.recognition.model.RecognitionResult

interface CardPreprocessor {
    suspend fun preprocess(input: RecognitionInput): CroppedCardImage?
}

interface OcrExtractor {
    suspend fun extract(image: CroppedCardImage, language: String): OcrFields

    /**
     * Leitura de uma faixa pequena com o rodapé (texto latino: sigla, idioma, número). Pode usar só
     * um reconhecedor, sem a segunda tentativa de escrita do [extract].
     */
    suspend fun extractFooter(image: CroppedCardImage, language: String): OcrFields = extract(image, language)

    /** Leitura da faixa do nome (topo da carta, recortada e ampliada): só nome e PS/HP. */
    suspend fun extractName(image: CroppedCardImage, language: String): OcrFields = extract(image, language)
}

/**
 * Relê o rodapé em resolução máxima quando a leitura da carta inteira não o confirmou (letras
 * pequenas demais, reflexo, texto sobre textura). Devolve os campos do rodapé lidos e o nome da
 * variante de imagem que funcionou, ou null.
 */
interface FooterRefiner {
    suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading?
}

data class FooterReading(val fields: OcrFields, val variant: String)

object NoOpFooterRefiner : FooterRefiner {
    override suspend fun refine(image: CroppedCardImage, fields: OcrFields, language: String): FooterReading? = null
}

/**
 * Relê a faixa do nome (região fixa no topo da carta endireitada), ampliada e com nitidez, quando a
 * leitura da carta inteira não achou o nome. Devolve os campos lidos (nome, PS/HP) ou null.
 */
interface NameRegionReader {
    suspend fun read(image: CroppedCardImage, language: String): OcrFields?
}

object NoOpNameRegionReader : NameRegionReader {
    override suspend fun read(image: CroppedCardImage, language: String): OcrFields? = null
}

interface CandidateCatalog {
    suspend fun findCandidates(fields: OcrFields, language: String): List<CatalogCardCandidate>

    /** Traduz o código impresso (ex.: `SVI`) para o `set.id` da TCGdex (ex.: `sv01`). */
    suspend fun resolveSetId(printedCode: String?): String? = null

    /**
     * Como [resolveSetId], mas pode usar o resto da leitura (número, total, idioma) para casar uma
     * sigla lida torta (ex.: chinês "J301C" → coleção "30THC" que tem a carta 036).
     */
    suspend fun resolveSetIdFor(fields: OcrFields, language: String): String? = resolveSetId(fields.setCode)

    /** O catálogo do idioma tem cartas sincronizadas no aparelho. */
    suspend fun hasCatalog(language: String): Boolean = true
}

interface VisualEmbedder {
    suspend fun embed(imageBytes: ByteArray): FloatArray
}

interface CandidateImageProvider {
    suspend fun getLowResImageBytes(tcgdexId: String, language: String): ByteArray?
}

/** Cache persistente dos embeddings das imagens oficiais (evita baixar/processar de novo). */
interface CandidateEmbeddingCache {
    suspend fun get(tcgdexId: String, language: String): FloatArray?
    suspend fun put(tcgdexId: String, language: String, embedding: FloatArray)
}

object NoOpCandidateEmbeddingCache : CandidateEmbeddingCache {
    override suspend fun get(tcgdexId: String, language: String): FloatArray? = null
    override suspend fun put(tcgdexId: String, language: String, embedding: FloatArray) = Unit
}

interface VisionFallbackProvider {
    val id: String
    suspend fun isConfigured(): Boolean
    suspend fun refine(
        croppedCardImage: ByteArray,
        hint: OcrFields,
        currentCandidates: List<CatalogCardCandidate>,
    ): FallbackSuggestion?
}

interface RecognitionPrivacyPolicy {
    suspend fun canSendLowConfidenceImages(): Boolean
}

interface CardRecognitionEngine {
    suspend fun recognize(input: RecognitionInput): RecognitionResult
}
