package pl.wsb.watchtime

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import pl.wsb.watchtime.data.local.entity.CommentEntity
import pl.wsb.watchtime.domain.model.WatchStats
import pl.wsb.watchtime.domain.usecase.CalculateWatchTimeUseCase

class WatchTimeCalculationTest {

    @Test
    fun `test exact formatting of 3 days 14 hours 20 minutes`() {
        // 3 dni = 3 * 24 * 60 = 4320 min
        // 14 godz = 14 * 60 = 840 min
        // 20 min
        // Łącznie = 4320 + 840 + 20 = 5180 min
        val totalMinutes = 5180
        val formatted = WatchStats.formatMinutes(totalMinutes)
        assertEquals("3 dni 14 godz. 20 min", formatted)
    }

    @Test
    fun `test formatting for years months days hours and minutes`() {
        // 1 rok (525600) + 2 mies. (86400) + 5 dni (7200) + 3 godz. (180) + 15 min = 619395 min
        val totalMinutes = 525600 + 86400 + 7200 + 180 + 15
        val formatted = WatchStats.formatMinutes(totalMinutes)
        assertEquals("1 rok 2 mies. 5 dni 3 godz. 15 min", formatted)
    }

    @Test
    fun `test formatting for zero minutes`() {
        val formatted = WatchStats.formatMinutes(0)
        assertEquals("0 min", formatted)
    }

    @Test
    fun `test formatting for hours and minutes without days`() {
        val totalMinutes = 145 // 2 godz. 25 min
        val formatted = WatchStats.formatMinutes(totalMinutes)
        assertEquals("2 godz. 25 min", formatted)
    }

    @Test
    fun `test calculation splits movies and tv series correctly`() {
        val useCase = CalculateWatchTimeUseCase(
            // W teście jednostkowym weryfikujemy czystą funkcję domenową
            watchRecordDao = object : pl.wsb.watchtime.data.local.dao.WatchRecordDao {
                override fun getAllRecords() = throw NotImplementedError()
                override suspend fun getAllRecordsDirect() = throw NotImplementedError()
                override fun getRecordsForMedia(mediaId: Long) = throw NotImplementedError()
                override suspend fun getRecordsForMediaDirect(mediaId: Long) = throw NotImplementedError()
                override fun getRecordsForSeason(mediaId: Long, seasonNumber: Int) = throw NotImplementedError()
                override suspend fun getRecordsForSeasonDirect(mediaId: Long, seasonNumber: Int) = throw NotImplementedError()
                override suspend fun getRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int) = throw NotImplementedError()
                override suspend fun insertRecord(record: pl.wsb.watchtime.data.local.entity.WatchRecordEntity) = 1L
                override suspend fun insertRecords(records: List<pl.wsb.watchtime.data.local.entity.WatchRecordEntity>) {}
                override suspend fun deleteRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int) {}
                override suspend fun deleteSeasonRecords(mediaId: Long, seasonNumber: Int) {}
                override suspend fun deleteAllRecordsForMedia(mediaId: Long) {}
                override fun getTotalWatchMinutes() = throw NotImplementedError()
                override fun getWatchMinutesByType(type: String) = throw NotImplementedError()
                override fun getWatchedMoviesCount() = throw NotImplementedError()
                override fun getWatchedEpisodesCount() = throw NotImplementedError()
            }
        )

        val records = listOf(
            "movie" to 120,
            "movie" to 150,
            "tv" to 45,
            "tv" to 55,
            "tv" to 60
        )

        val stats = useCase.calculateFromRecords(records)

        assertEquals(270, stats.movieMinutes)
        assertEquals(2, stats.watchedMoviesCount)
        assertEquals(160, stats.tvMinutes)
        assertEquals(3, stats.watchedEpisodesCount)
        assertEquals(430, stats.totalMinutes)
    }

    @Test
    fun `test negative duration throws IllegalArgumentException`() {
        val useCase = CalculateWatchTimeUseCase(
            watchRecordDao = object : pl.wsb.watchtime.data.local.dao.WatchRecordDao {
                override fun getAllRecords() = throw NotImplementedError()
                override suspend fun getAllRecordsDirect() = throw NotImplementedError()
                override fun getRecordsForMedia(mediaId: Long) = throw NotImplementedError()
                override suspend fun getRecordsForMediaDirect(mediaId: Long) = throw NotImplementedError()
                override fun getRecordsForSeason(mediaId: Long, seasonNumber: Int) = throw NotImplementedError()
                override suspend fun getRecordsForSeasonDirect(mediaId: Long, seasonNumber: Int) = throw NotImplementedError()
                override suspend fun getRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int) = throw NotImplementedError()
                override suspend fun insertRecord(record: pl.wsb.watchtime.data.local.entity.WatchRecordEntity) = 1L
                override suspend fun insertRecords(records: List<pl.wsb.watchtime.data.local.entity.WatchRecordEntity>) {}
                override suspend fun deleteRecord(mediaId: Long, seasonNumber: Int, episodeNumber: Int) {}
                override suspend fun deleteSeasonRecords(mediaId: Long, seasonNumber: Int) {}
                override suspend fun deleteAllRecordsForMedia(mediaId: Long) {}
                override fun getTotalWatchMinutes() = throw NotImplementedError()
                override fun getWatchMinutesByType(type: String) = throw NotImplementedError()
                override fun getWatchedMoviesCount() = throw NotImplementedError()
                override fun getWatchedEpisodesCount() = throw NotImplementedError()
            }
        )

        try {
            useCase.calculateFromRecords(listOf("movie" to -50))
            fail("Powinien zostać wyrzucony wyjątek dla ujemnego czasu trwania!")
        } catch (e: IllegalArgumentException) {
            assertEquals("Czas trwania seansu nie może być ujemny!", e.message)
        }
    }

    @Test
    fun `test empty comment content throws IllegalArgumentException`() {
        try {
            CommentEntity(
                mediaId = 456L,
                author = "Jan",
                content = "   ",
                rating = 8
            )
            fail("Pusty komentarz powinien zostać odrzucony!")
        } catch (e: IllegalArgumentException) {
            assertEquals("Treść komentarza nie może być pusta!", e.message)
        }
    }

    @Test
    fun `test out of range comment rating throws IllegalArgumentException`() {
        try {
            CommentEntity(
                mediaId = 456L,
                author = "Jan",
                content = "Świetny odcinek",
                rating = 11
            )
            fail("Ocena spoza zakresu 1-10 powinna zostać odrzucona!")
        } catch (e: IllegalArgumentException) {
            assertEquals("Ocena musi mieścić się w przedziale od 1 do 10", e.message)
        }
    }
}
