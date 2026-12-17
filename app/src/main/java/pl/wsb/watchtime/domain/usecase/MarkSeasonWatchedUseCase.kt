package pl.wsb.watchtime.domain.usecase

import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity
import pl.wsb.watchtime.data.remote.TmdbApiService
import pl.wsb.watchtime.data.remote.model.TmdbEpisodeSummary

class MarkSeasonWatchedUseCase(
    private val watchRecordDao: WatchRecordDao,
    private val tmdbApiService: TmdbApiService
) {
    /**
     * Oznacza cały sezon serialu jako obejrzany.
     * Pobiera dokładną listę odcinków wraz z czasami trwania z TMDB API
     * (lub generuje listę na podstawie liczby odcinków i średniego czasu trwania).
     */
    suspend fun markSeasonAsWatched(
        mediaId: Long,
        seasonNumber: Int,
        fallbackEpisodeCount: Int = 10,
        fallbackDurationMinutes: Int = 45
    ): Result<Int> {
        return try {
            val recordsToInsert = mutableListOf<WatchRecordEntity>()
            val currentTime = System.currentTimeMillis()

            try {
                // Próba pobrania szczegółowych metadanych sezonu z TMDB (pomijając nieemitowane jeszcze odcinki!)
                val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val seasonDetails = tmdbApiService.getTvSeasonDetails(mediaId, seasonNumber)
                for (ep in seasonDetails.episodes) {
                    val airDate = ep.airDate?.trim().orEmpty()
                    if (airDate.length >= 10 && airDate.take(10) > todayIso) {
                        continue // Nie oznaczaj odcinków, które jeszcze nie wyszły!
                    }
                    val duration = ep.runtime ?: fallbackDurationMinutes
                    recordsToInsert.add(
                        WatchRecordEntity(
                            mediaId = mediaId,
                            seasonNumber = seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            episodeTitle = ep.name,
                            watchedAt = currentTime,
                            durationMinutes = if (duration > 0) duration else fallbackDurationMinutes
                        )
                    )
                }
            } catch (e: Exception) {
                // W trybie offline lub przy braku sieci wstawiamy fallback
                for (epNum in 1..fallbackEpisodeCount) {
                    recordsToInsert.add(
                        WatchRecordEntity(
                            mediaId = mediaId,
                            seasonNumber = seasonNumber,
                            episodeNumber = epNum,
                            episodeTitle = "Odcinek $epNum",
                            watchedAt = currentTime,
                            durationMinutes = fallbackDurationMinutes
                        )
                    )
                }
            }

            watchRecordDao.insertRecords(recordsToInsert)
            Result.success(recordsToInsert.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Odznacza cały sezon (usuwa wszystkie rekordy seansów dla danego sezonu).
     */
    suspend fun unmarkSeason(mediaId: Long, seasonNumber: Int): Result<Unit> {
        return try {
            watchRecordDao.deleteSeasonRecords(mediaId, seasonNumber)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Przełącza status pojedynczego odcinka (obejrzany / nieobejrzany).
     */
    suspend fun toggleEpisode(
        mediaId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String?,
        durationMinutes: Int
    ): Boolean {
        val existing = watchRecordDao.getRecord(mediaId, seasonNumber, episodeNumber)
        return if (existing != null) {
            watchRecordDao.deleteRecord(mediaId, seasonNumber, episodeNumber)
            false // oznaczono jako nieobejrzany
        } else {
            watchRecordDao.insertRecord(
                WatchRecordEntity(
                    mediaId = mediaId,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    durationMinutes = if (durationMinutes > 0) durationMinutes else 45
                )
            )
            true // oznaczono jako obejrzany
        }
    }
}
