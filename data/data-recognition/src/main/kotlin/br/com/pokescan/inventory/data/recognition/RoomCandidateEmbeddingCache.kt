package br.com.pokescan.inventory.data.recognition

import br.com.pokescan.inventory.core.common.ClockProvider
import br.com.pokescan.inventory.core.database.dao.VisionEmbeddingDao
import br.com.pokescan.inventory.core.database.entity.VisionEmbeddingEntity
import br.com.pokescan.inventory.domain.recognition.CandidateEmbeddingCache
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject

class RoomCandidateEmbeddingCache @Inject constructor(
    private val dao: VisionEmbeddingDao,
    private val clockProvider: ClockProvider,
) : CandidateEmbeddingCache {

    override suspend fun get(tcgdexId: String, language: String): FloatArray? {
        val entity = dao.find(key(tcgdexId, language), MODEL_VERSION) ?: return null
        return decode(entity.vector).takeIf { it.size == entity.dim }
    }

    override suspend fun put(tcgdexId: String, language: String, embedding: FloatArray) {
        dao.upsert(
            VisionEmbeddingEntity(
                tcgdexId = key(tcgdexId, language),
                modelVersion = MODEL_VERSION,
                dim = embedding.size,
                vector = encode(embedding),
                createdAt = clockProvider.now(),
            ),
        )
    }

    private fun key(tcgdexId: String, language: String) = "$language:$tcgdexId"

    internal companion object {
        /** Trocar ao mudar o modelo .tflite para invalidar o cache. */
        const val MODEL_VERSION = "mobilenet_v3_small_float32_v1"

        fun encode(vector: FloatArray): ByteArray {
            val buffer = ByteBuffer.allocate(vector.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            vector.forEach { buffer.putFloat(it) }
            return buffer.array()
        }

        fun decode(bytes: ByteArray): FloatArray {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(bytes.size / Float.SIZE_BYTES) { buffer.getFloat() }
        }
    }
}
