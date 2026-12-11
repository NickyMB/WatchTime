package pl.wsb.watchtime.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.domain.model.WatchStats

class CalculateWatchTimeUseCase(
    private val watchRecordDao: WatchRecordDao
) {
    /**
     * Strumień statystyk czasu oglądania aktualizowany w czasie rzeczywistym
     * przy każdej zmianie w bazie danych Room.
     */
    fun execute(): Flow<WatchStats> {
        val totalMinutesFlow = watchRecordDao.getTotalWatchMinutes()
        val movieMinutesFlow = watchRecordDao.getWatchMinutesByType("movie")
        val tvMinutesFlow = watchRecordDao.getWatchMinutesByType("tv")
        val moviesCountFlow = watchRecordDao.getWatchedMoviesCount()
        val episodesCountFlow = watchRecordDao.getWatchedEpisodesCount()

        return combine(
            totalMinutesFlow,
            movieMinutesFlow,
            tvMinutesFlow,
            moviesCountFlow,
            episodesCountFlow
        ) { total, movieMin, tvMin, movieCount, epCount ->
            WatchStats(
                totalMinutes = total,
                movieMinutes = movieMin,
                tvMinutes = tvMin,
                watchedMoviesCount = movieCount,
                watchedEpisodesCount = epCount
            )
        }
    }

    /**
     * Pomocnicza czysta funkcja przeliczania listy rekordów (przydatna w testach jednostkowych)
     */
    fun calculateFromRecords(records: List<Pair<String, Int>>): WatchStats {
        var movieMin = 0
        var tvMin = 0
        var movieCount = 0
        var tvCount = 0

        for ((type, duration) in records) {
            require(duration >= 0) { "Czas trwania seansu nie może być ujemny!" }
            if (type == "movie") {
                movieMin += duration
                movieCount++
            } else if (type == "tv") {
                tvMin += duration
                tvCount++
            }
        }

        return WatchStats(
            totalMinutes = movieMin + tvMin,
            movieMinutes = movieMin,
            tvMinutes = tvMin,
            watchedMoviesCount = movieCount,
            watchedEpisodesCount = tvCount
        )
    }
}
