package pl.wsb.watchtime.data.local.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import pl.wsb.watchtime.data.local.entity.CommentEntity

@Dao
interface CommentDao {
    @Query("SELECT * FROM comments WHERE mediaId = :mediaId ORDER BY createdAt DESC")
    fun getCommentsForMedia(mediaId: Long): Flow<List<CommentEntity>>

    @Query("SELECT * FROM comments WHERE mediaId = :mediaId AND seasonNumber = 0 AND episodeNumber = 0 ORDER BY createdAt DESC")
    suspend fun getCommentsForMediaDirect(mediaId: Long): List<CommentEntity>

    @Query("SELECT * FROM comments WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber AND episodeNumber = :episodeNumber ORDER BY createdAt DESC")
    suspend fun getCommentsForEpisodeDirect(mediaId: Long, seasonNumber: Int, episodeNumber: Int): List<CommentEntity>

    @Query("UPDATE comments SET likesCount = likesCount + 1 WHERE id = :id")
    suspend fun incrementLikes(id: Long)

    @Query("SELECT * FROM comments ORDER BY createdAt DESC")
    fun getAllComments(): Flow<List<CommentEntity>>

    @Query("SELECT * FROM comments ORDER BY createdAt DESC")
    suspend fun getAllCommentsDirect(): List<CommentEntity>

    @Query("SELECT * FROM comments WHERE isSyncedToGoogle = 0")
    suspend fun getUnsyncedComments(): List<CommentEntity>

    @Query("SELECT AVG(rating) FROM comments WHERE mediaId = :mediaId")
    fun getAverageRatingForMedia(mediaId: Long): Flow<Double?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComment(comment: CommentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComments(comments: List<CommentEntity>)

    @Query("UPDATE comments SET isSyncedToGoogle = 1 WHERE id = :id")
    suspend fun markAsSynced(id: Long)

    @Delete
    suspend fun deleteComment(comment: CommentEntity)
}
