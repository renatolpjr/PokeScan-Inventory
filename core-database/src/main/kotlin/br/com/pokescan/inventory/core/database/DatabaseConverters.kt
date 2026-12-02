package br.com.pokescan.inventory.core.database

import androidx.room.TypeConverter
import br.com.pokescan.inventory.core.model.BatchStatus
import br.com.pokescan.inventory.core.model.CardVersion
import br.com.pokescan.inventory.core.model.Condition
import br.com.pokescan.inventory.core.model.QueueStatus
import br.com.pokescan.inventory.core.model.ReviewStatus
import br.com.pokescan.inventory.core.model.SourceType

class DatabaseConverters {
    @TypeConverter fun fromCondition(value: Condition): String = value.name
    @TypeConverter fun toCondition(value: String): Condition = Condition.valueOf(value)

    @TypeConverter fun fromCardVersion(value: CardVersion): String = value.name
    @TypeConverter fun toCardVersion(value: String): CardVersion = CardVersion.valueOf(value)

    @TypeConverter fun fromReviewStatus(value: ReviewStatus): String = value.name
    @TypeConverter fun toReviewStatus(value: String): ReviewStatus = ReviewStatus.valueOf(value)

    @TypeConverter fun fromBatchStatus(value: BatchStatus): String = value.name
    @TypeConverter fun toBatchStatus(value: String): BatchStatus = BatchStatus.valueOf(value)

    @TypeConverter fun fromSourceType(value: SourceType): String = value.name
    @TypeConverter fun toSourceType(value: String): SourceType = SourceType.valueOf(value)

    @TypeConverter fun fromQueueStatus(value: QueueStatus): String = value.name
    @TypeConverter fun toQueueStatus(value: String): QueueStatus = QueueStatus.valueOf(value)

    @TypeConverter fun fromStringList(value: List<String>): String = value.joinToString(",")
    @TypeConverter fun toStringList(value: String): List<String> = if (value.isBlank()) emptyList() else value.split(',')
}
