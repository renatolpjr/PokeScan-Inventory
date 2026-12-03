package br.com.pokescan.inventory.vision.embedding

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import br.com.pokescan.inventory.domain.recognition.VisualEmbedder
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.LinkedHashMap
import javax.inject.Inject

private const val TAG = "MediaPipeVisualEmbedder"
private const val MODEL_ASSET_PATH = "mobilenet_v3_small_embedder.tflite"
private const val CACHE_LIMIT = 128

internal interface ByteArrayEmbeddingEngine {
    fun isAvailable(): Boolean
    fun embed(imageBytes: ByteArray): FloatArray?
}

internal class MediaPipeByteArrayEmbeddingEngine(
    private val context: Context,
) : ByteArrayEmbeddingEngine {

    private val embedder: ImageEmbedder? by lazy {
        if (!BuildConfig.MEDIAPIPE_EMBEDDER_ENABLED) {
            Log.w(TAG, "Embedder MediaPipe desativado por configuração. Usando fallback stub.")
            return@lazy null
        }

        val hasModel = runCatching {
            context.assets.open(MODEL_ASSET_PATH).close()
            true
        }.getOrElse {
            if (it is FileNotFoundException) {
                Log.w(TAG, "Modelo MediaPipe não encontrado em assets ($MODEL_ASSET_PATH). Usando fallback stub.")
            } else {
                Log.w(TAG, "Falha ao validar modelo MediaPipe: ${it.javaClass.simpleName}. Usando fallback stub.")
            }
            false
        }
        if (!hasModel) return@lazy null

        runCatching {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET_PATH)
                .build()
            val options = ImageEmbedder.ImageEmbedderOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.IMAGE)
                .build()
            ImageEmbedder.createFromOptions(context, options)
        }.getOrElse {
            Log.w(TAG, "Falha ao inicializar ImageEmbedder (${it.javaClass.simpleName}). Usando fallback stub.")
            null
        }
    }

    override fun isAvailable(): Boolean = embedder != null

    override fun embed(imageBytes: ByteArray): FloatArray? {
        val embedderInstance = embedder ?: return null
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return null
        val mpImage = BitmapImageBuilder(bitmap).build()
        val result = runCatching { embedderInstance.embed(mpImage) }.getOrNull() ?: return null
        val vector = result.embeddingResult().embeddings().firstOrNull()?.floatEmbedding() ?: return null
        return EmbeddingMath.normalizeL2(vector)
    }
}

class MediaPipeVisualEmbedder internal constructor(
    private val engine: ByteArrayEmbeddingEngine,
) : VisualEmbedder {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(MediaPipeByteArrayEmbeddingEngine(context))

    private val cache = object : LinkedHashMap<String, FloatArray>(CACHE_LIMIT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean {
            return size > CACHE_LIMIT
        }
    }

    override suspend fun embed(imageBytes: ByteArray): FloatArray {
        val hash = sha256Hex(imageBytes)
        synchronized(cache) {
            cache[hash]?.let { return it.copyOf() }
        }

        val embedded = engine.embed(imageBytes)
        val output = if (embedded != null && embedded.isNotEmpty()) {
            EmbeddingMath.normalizeL2(embedded)
        } else {
            stubEmbedding(imageBytes)
        }

        synchronized(cache) {
            cache[hash] = output
        }
        return output.copyOf()
    }

    private fun stubEmbedding(imageBytes: ByteArray): FloatArray {
        val digest = MessageDigest.getInstance("SHA-256").digest(imageBytes)
        val vector = FloatArray(32) { idx ->
            val raw = digest[idx].toInt() and 0xFF
            (raw / 255f) * 2f - 1f
        }
        return EmbeddingMath.normalizeL2(vector)
    }

    private fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return buildString(digest.size * 2) {
            digest.forEach { append("%02x".format(it)) }
        }
    }
}
