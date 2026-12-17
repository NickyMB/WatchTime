package pl.wsb.watchtime.data.local.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity

@Dao
interface WatchRecordDao {
    @Query("SELECT * FROM watch_records ORDER BY watchedAt DESC")
    fun getAllRecords(): Flow<List<WatchRecordEntity>>

    @Query("SELECT * FROM watch_records ORDER BY watchedAt DESC")
    suspend fun getAllRecordsDirect(): List<WatchRecordEntity>

    @Query("SELECT * FROM watch_records WHERE mediaId = :mediaId")
    fun getRecordsForMedia(mediaId: Long): Flow<List<WatchRecordEntity>>

    @Query("SELECT * FROM watch_records WHERE mediaId = :mediaId")
    suspend fun getRecordsForMediaDirect(mediaId: Long): List<WatchRecordEntity>

    @Query("SELECT * FROM watch_records WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber")
    fun getRecordsForSeason(mediaId: Long, seasonNumber: Int): Flow<List<WatchRecordEntity>>

    @Query("SELECT * FROM watch_records WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber")
    suspend fun getRecordsForSeasonDirect(mediaId: Long, seasonNumber: Int): List<WatchRecordEntity>

    @Query("SELECT * FROM watch_records WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber AND episodeNumber = :episodeNumber LIMIT 1")
    suspend fun getRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int): WatchRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: WatchRecordEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecords(records: List<WatchRecordEntity>)

    @Query("DELETE FROM watch_records WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber AND episodeNumber = :episodeNumber")
    suspend fun deleteRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int)

    @Query("DELETE FROM watch_records WHERE mediaId = :mediaId AND seasonNumber = :seasonNumber")
    suspend fun deleteSeasonRecords(mediaId: Long, seasonNumber: Int)

    @Query("DELETE FROM watch_records WHERE mediaId = :mediaId")
    suspend fun deleteAllRecordsForMedia(mediaId: Long)

    // Agregacje czasu (WatchTime):
    @Query("SELECT COALESCE(SUM(durationMinutes), 0) FROM watch_records")
    fun getTotalWatchMinutes(): Flow<Int>

    @Query("""
        SELECT COALESCE(SUM(wr.durationMinutes), 0) 
        FROM watch_records wr
        INNER JOIN media_items mi ON wr.mediaId = mi.id
        WHERE mi.mediaType = :type
    """)
    fun getWatchMinutesByType(type: String): Flow<Int>

    @Query("""
        SELECT COUNT(*) 
        FROM watch_records wr
        INNER JOIN media_items mi ON wr.mediaId = mi.id
        WHERE mi.mediaType = 'movie'
    """)
    fun getWatchedMoviesCount(): Flow<Int>

    @Query("""
        SELECT COUNT(*) 
        FROM watch_records wr
        INNER JOIN media_items mi ON wr.mediaId = mi.id
        WHERE mi.mediaType = 'tv'
    """)
    fun getWatchedEpisodesCount(): Flow<Int>
}
