package pl.wsb.watchtime.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.wsb.watchtime.data.local.dao.CommentDao
import pl.wsb.watchtime.data.local.dao.MediaDao
import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.data.local.entity.CommentEntity
import pl.wsb.watchtime.data.local.entity.MediaEntity
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity
import java.util.Calendar

@Database(
    entities = [MediaEntity::class, WatchRecordEntity::class, CommentEntity::class],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao
    abstract fun watchRecordDao(): WatchRecordDao
    abstract fun commentDao(): CommentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "watchtime_database"
                )
                    .fallbackToDestructiveMigration()
                    .addCallback(DatabaseCallback())
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateInitialDemoData(database)
                    }
                }
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        val existing = database.mediaDao().getAllMediaDirect()
                        if (existing.isEmpty()) {
                            populateInitialDemoData(database)
                        }
                    }
                }
            }

            private suspend fun populateInitialDemoData(db: AppDatabase) {
                val mediaDao = db.mediaDao()
                val watchDao = db.watchRecordDao()
                val commentDao = db.commentDao()

                // Seriale z interfejsu (The Simpsons, Solar Opposites, Rick and Morty)
                val simpsons = MediaEntity(
                    id = 456L,
                    title = "The Simpsons",
                    mediaType = "tv",
                    posterPath = "/zBs57sM3Q3aPTEVfK4x76HGDseC.jpg",
                    backdropPath = "/jIArNHIekrCSVgdMbKPAXpPY03Y.jpg",
                    overview = "Marge, Homer, Bart, Lisa i Maggie Simpsonowie mieszkają na przedmieściu Springfield, przeciętnego amerykańskiego miasteczka.",
                    releaseDate = "1989-12-17",
                    runtimeMinutes = 23,
                    numberOfSeasons = 38,
                    numberOfEpisodes = 801,
                    genres = "Animacja, Komedia",
                    voteAverage = 8.0,
                    inLibrary = true
                )

                val solarOpposites = MediaEntity(
                    id = 89107L,
                    title = "Solar Opposites",
                    mediaType = "tv",
                    posterPath = "/7Nsyb39K25x0XqQeMskXk9P0j7Z.jpg",
                    backdropPath = "/f2K9P0HjLqX3sEevX2o8Rj6zL7G.jpg",
                    overview = "Grupa kosmitów rozbija się na Ziemi i musi zamieszkać w Ameryce.",
                    releaseDate = "2020-05-08",
                    runtimeMinutes = 22,
                    numberOfSeasons = 5,
                    numberOfEpisodes = 59,
                    genres = "Animacja, Komedia, Sci-Fi",
                    voteAverage = 7.8,
                    inLibrary = true
                )

                val rickAndMorty = MediaEntity(
                    id = 60625L,
                    title = "Rick and Morty",
                    mediaType = "tv",
                    posterPath = "/8kOWDBK6XlPUzckuHDo3wwVRFwt.jpg",
                    backdropPath = "/7q4h6fS7pC2e8Fz7M6E4sYf4W2L.jpg",
                    overview = "Genialny, lecz zgorzkniały naukowiec Rick pociąga swojego nieśmiałego wnuka Morty'ego w szalone przygody po całym wszechświecie.",
                    releaseDate = "2013-12-02",
                    runtimeMinutes = 22,
                    numberOfSeasons = 7,
                    numberOfEpisodes = 91,
                    genres = "Animacja, Komedia, Sci-Fi",
                    voteAverage = 8.7,
                    inLibrary = true
                )

                val breakingBad = MediaEntity(
                    id = 1396L,
                    title = "Breaking Bad",
                    mediaType = "tv",
                    posterPath = "/ztkUQFLlC19CCMYHW9o1zWhJRNq.jpg",
                    backdropPath = "/tsRyrv3Mu4H7C1M1y2e8q2Q5Q8.jpg",
                    overview = "Nauczyciel chemii ze zdiagnozowanym rakiem płuc zaczyna produkować metamfetaminę, aby zabezpieczyć finansowo swoją rodzinę.",
                    releaseDate = "2008-01-20",
                    runtimeMinutes = 47,
                    numberOfSeasons = 5,
                    numberOfEpisodes = 62,
                    genres = "Dramat, Kryminał",
                    voteAverage = 8.9,
                    inLibrary = true
                )

                val inception = MediaEntity(
                    id = 27205L,
                    title = "Incepcja",
                    mediaType = "movie",
                    posterPath = "/edv5CZvWj09upOsy2Y6IwDhK8bt.jpg",
                    backdropPath = "/8ZTVqvKDQ8emSGUEMjsS4yHAwrp.jpg",
                    overview = "Złodziej wykradający sekrety z ludzkiej podświadomości otrzymuje zlecenie wszczepienia idei do umysłu spadkobiercy imperium.",
                    releaseDate = "2010-07-16",
                    runtimeMinutes = 148,
                    numberOfSeasons = 0,
                    numberOfEpisodes = 0,
                    genres = "Akcja, Sci-Fi, Przygodowy",
                    voteAverage = 8.4,
                    inLibrary = true
                )

                val interstellar = MediaEntity(
                    id = 157336L,
                    title = "Interstellar",
                    mediaType = "movie",
                    posterPath = "/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg",
                    backdropPath = "/rAiYTfKGqDCRIIqo664sY9XZIvQ.jpg",
                    overview = "Zespół badaczy wyrusza w podróż przez tunel czasoprzestrzenny w poszukiwaniu nowego domu dla ludzkości.",
                    releaseDate = "2014-11-05",
                    runtimeMinutes = 169,
                    numberOfSeasons = 0,
                    numberOfEpisodes = 0,
                    genres = "Przygodowy, Dramat, Sci-Fi",
                    voteAverage = 8.4,
                    inLibrary = true
                )

                val archivedHistory = MediaEntity(
                    id = 999999L,
                    title = "Archiwum obejrzanych seriali",
                    mediaType = "tv",
                    posterPath = null,
                    backdropPath = null,
                    overview = "Historyczne seanse zaimportowane do statystyk.",
                    releaseDate = "2020-01-01",
                    runtimeMinutes = 49,
                    numberOfSeasons = 10,
                    numberOfEpisodes = 124,
                    genres = "Serial",
                    voteAverage = 8.0,
                    inLibrary = false
                )

                mediaDao.insertMediaList(
                    listOf(
                        simpsons,
                        solarOpposites,
                        rickAndMorty,
                        breakingBad,
                        inception,
                        interstellar,
                        archivedHistory
                    )
                )

                // Daty:
                // 1) Listopad 2026: 14.11.2026 10:09 -> 23 min
                val calNov = Calendar.getInstance().apply {
                    set(2026, Calendar.NOVEMBER, 14, 10, 9, 0)
                }
                val novTimestamp = calNov.timeInMillis

                // 2) Lipiec 2026 -> 6642 min
                val calJul = Calendar.getInstance().apply {
                    set(2026, Calendar.JULY, 15, 12, 0, 0)
                }
                val julTimestamp = calJul.timeInMillis

                val records = mutableListOf<WatchRecordEntity>()

                // Simpsons - S5E1 obejrzany w listopadzie 2026 (23 min)
                records.add(
                    WatchRecordEntity(
                        mediaId = 456L,
                        seasonNumber = 5,
                        episodeNumber = 1,
                        episodeTitle = "Homer's Barbershop Quartet",
                        watchedAt = novTimestamp,
                        durationMinutes = 23
                    )
                )

                // Simpsons - 15 kolejnych odcinków w sezonie 37 (łącznie 16 obejrzanych odcinków Simpsonów)
                for (ep in 1..15) {
                    records.add(
                        WatchRecordEntity(
                            mediaId = 456L,
                            seasonNumber = 37,
                            episodeNumber = ep,
                            episodeTitle = "S37E$ep",
                            watchedAt = julTimestamp + ep * 3600000L,
                            durationMinutes = 22
                        )
                    )
                }

                // Solar Opposites - 11 obejrzanych odcinków w sezonie 5 (S5E1 do S5E11)
                for (ep in 1..11) {
                    records.add(
                        WatchRecordEntity(
                            mediaId = 89107L,
                            seasonNumber = 5,
                            episodeNumber = ep,
                            episodeTitle = "S5E$ep",
                            watchedAt = julTimestamp + (16 + ep) * 3600000L,
                            durationMinutes = 22
                        )
                    )
                }

                // Pozostałe odcinki z lipca, aby łączna liczba odcinków wynosiła 151, a łączny czas 6665 min:
                // Dotychczas dodano: 1 + 15 + 11 = 27 odcinków.
                // Minuty dotychczas: 23 + (15 * 22) + (11 * 22) = 23 + 330 + 242 = 595 min.
                // Potrzebujemy: 151 - 27 = 124 odcinki.
                // Łączne minuty potrzebne: 6665 - 595 = 6070 min w lipcu (dla 124 odcinków).
                // 6070 / 124 = ~48.95 min na odcinek (np. 122 odcinki po 49 min + 2 odcinki po 46 min = 5978 + 92 = 6070 min).
                val remainingEpisodes = 124
                var remainingMinutes = 6070
                for (i in 1..remainingEpisodes) {
                    val dur = if (i == remainingEpisodes) remainingMinutes else (remainingMinutes / (remainingEpisodes - i + 1))
                    remainingMinutes -= dur
                    records.add(
                        WatchRecordEntity(
                            mediaId = 999999L,
                            seasonNumber = 10,
                            episodeNumber = i,
                            episodeTitle = "Archiwalny seans $i",
                            watchedAt = julTimestamp + (28 + i) * 1800000L,
                            durationMinutes = dur
                        )
                    )
                }

                watchDao.insertRecords(records)

                // Domyślny komentarz demonstracyjny
                commentDao.insertComment(
                    CommentEntity(
                        mediaId = 456L,
                        author = "Kamil",
                        content = "Jeden z najlepszych seriali animowanych w historii telewizji!",
                        rating = 10,
                        createdAt = System.currentTimeMillis() - 86400000L
                    )
                )
            }
        }
    }
}
