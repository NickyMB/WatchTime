package pl.wsb.watchtime.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "comments",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["mediaId"])]
)
data class CommentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val mediaId: Long,
    val seasonNumber: Int = 0, // 0 = komentarz do całego serialu/filmu
    val episodeNumber: Int = 0, // 0 = komentarz do całego serialu/filmu
    val author: String,
    val content: String,
    val rating: Int, // Ocena od 1 do 10
    val createdAt: Long = System.currentTimeMillis(),
    val isPublic: Boolean = true,
    val likesCount: Int = 0,
    val isSyncedToGoogle: Boolean = false
) {
    init {
        require(content.isNotBlank()) { "Treść komentarza nie może być pusta!" }
        require(rating in 1..10) { "Ocena musi mieścić się w przedziale od 1 do 10" }
    }
}
