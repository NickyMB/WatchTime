package pl.wsb.watchtime.data.local.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import pl.wsb.watchtime.data.local.entity.MediaEntity

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items ORDER BY title ASC")
    fun getAllMedia(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media_items ORDER BY title ASC")
    suspend fun getAllMediaDirect(): List<MediaEntity>

    @Query("SELECT * FROM media_items WHERE id = :id")
    fun getMediaById(id: Long): Flow<MediaEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id")
    suspend fun getMediaByIdDirect(id: Long): MediaEntity?

    @Query("SELECT * FROM media_items WHERE inLibrary = 1")
    fun getLibraryMedia(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media_items WHERE inLibrary = 1")
    suspend fun getLibraryMediaDirect(): List<MediaEntity>

    @Query("UPDATE media_items SET inLibrary = :inLibrary WHERE id = :id")
    suspend fun setInLibrary(id: Long, inLibrary: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMedia(media: MediaEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMediaList(mediaList: List<MediaEntity>)

    @Update
    suspend fun updateMedia(media: MediaEntity)

    @Delete
    suspend fun deleteMedia(media: MediaEntity)

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteMediaById(id: Long)
}
