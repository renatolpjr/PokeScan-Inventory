package br.com.pokescan.inventory.feature.capture.picker

import br.com.pokescan.inventory.core.model.QueueStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QueueEntryMapperTest {
    @Test
    fun `mapeia uris preservando ordem batch e status pending`() {
        val result = QueueEntryMapper.fromUris(
            batchId = "batch-123",
            uris = listOf("content://a", "content://b", "content://c"),
            startOrderIndex = 7,
        )

        assertThat(result).hasSize(3)
        assertThat(result.map { it.orderIndex }).containsExactly(7, 8, 9).inOrder()
        assertThat(result.map { it.batchId }.distinct()).containsExactly("batch-123")
        assertThat(result.map { it.status }.distinct()).containsExactly(QueueStatus.PENDING)
    }
}
