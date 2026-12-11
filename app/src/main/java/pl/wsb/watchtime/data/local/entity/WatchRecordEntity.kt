package pl.wsb.watchtime.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_records",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["mediaId", "seasonNumber", "episodeNumber"], unique = true)
    ]
)
data class WatchRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val mediaId: Long,
    val seasonNumber: Int, // 0 dla filmów
    val episodeNumber: Int, // 0 dla filmów
    val episodeTitle: String? = null,
    val watchedAt: Long = System.currentTimeMillis(),
    val durationMinutes: Int // Czas trwania tego konkretnego seansu (minuty)
) {
    init {
        require(durationMinutes >= 0) { "Czas trwania seansu nie może być ujemny!" }
    }
}
