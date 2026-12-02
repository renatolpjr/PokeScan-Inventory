package br.com.pokescan.inventory.feature.capture.picker

import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.domain.inventory.QueueEntryInput

data class QueueEntryDraft(
    val batchId: String,
    val uri: String,
    val orderIndex: Int,
    val status: QueueStatus = QueueStatus.PENDING,
)

object QueueEntryMapper {
    fun fromUris(batchId: String, uris: List<String>, startOrderIndex: Int = 0): List<QueueEntryDraft> {
        return uris.mapIndexed { index, uri ->
            QueueEntryDraft(
                batchId = batchId,
                uri = uri,
                orderIndex = startOrderIndex + index,
            )
        }
    }

    fun toDomainInputs(entries: List<QueueEntryDraft>): List<QueueEntryInput> {
        return entries.map {
            QueueEntryInput(
                batchId = it.batchId,
                uri = it.uri,
                orderIndex = it.orderIndex,
            )
        }
    }
}
