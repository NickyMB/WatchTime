package pl.wsb.watchtime.domain.usecase

import pl.wsb.watchtime.data.local.dao.MediaDao
import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.data.remote.TmdbApiService
import pl.wsb.watchtime.data.remote.model.TmdbSearchResult

class RecommendationEngineUseCase(
    private val mediaDao: MediaDao,
    private val watchRecordDao: WatchRecordDao,
    private val tmdbApiService: TmdbApiService
) {
    /**
     * Generuje propozycje seriali i filmów na bazie kategorii (gatunków) już obejrzanych tytułów.
     * Wszystkie już obejrzane oraz znajdujące się w bibliotece pozycje są bezwzględnie wykluczane.
     */
    suspend fun getRecommendations(): List<TmdbSearchResult> {
        return try {
            val watchedRecords = watchRecordDao.getAllRecordsDirect()
            val watchedIds = watchedRecords.map { it.mediaId }.toSet()
            val libraryIds = mediaDao.getLibraryMediaDirect().map { it.id }.toSet()
            val excludedIds = (watchedIds + libraryIds).toMutableSet()

            val watchedTvIds = mutableListOf<Long>()
            val watchedMovieIds = mutableListOf<Long>()
            for (id in watchedIds) {
                val media = mediaDao.getMediaByIdDirect(id)
                when (media?.mediaType) {
                    "tv" -> watchedTvIds.add(id)
                    "movie" -> watchedMovieIds.add(id)
                }
            }

            val tvRecs = buildCategoryRecommendations(
                seedIds = watchedTvIds.take(4),
                mediaType = "tv",
                excludedIds = excludedIds
            )
            val movieRecs = buildCategoryRecommendations(
                seedIds = watchedMovieIds.take(4),
                mediaType = "movie",
                excludedIds = excludedIds
            )

            // Jeśli dla któregoś typu brak jeszcze obejrzanych pozycji, uzupełnij trendami (wykluczając obejrzane)
            val combined = (tvRecs + movieRecs).toMutableList()
            val seenIds = combined.map { it.id }.toMutableSet()

            if (tvRecs.size < 4 || movieRecs.size < 4) {
                try {
                    val trending = tmdbApiService.getTrendingWeekly().results
                    for (item in trending) {
                        val type = item.effectiveMediaType
                        if ((type == "tv" || type == "movie") &&
                            item.id !in excludedIds &&
                            seenIds.add(item.id)
                        ) {
                            combined.add(item.copy(mediaType = type))
                        }
                    }
                } catch (_: Exception) {
                    // offline
                }
            }

            combined.filter { it.id !in excludedIds }.take(24)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun buildCategoryRecommendations(
        seedIds: List<Long>,
        mediaType: String,
        excludedIds: Set<Long>
    ): List<TmdbSearchResult> {
        if (seedIds.isEmpty()) return emptyList()

        val genreFreq = mutableMapOf<Int, Int>()
        val collected = mutableListOf<TmdbSearchResult>()
        val localSeen = mutableSetOf<Long>()

        for (id in seedIds) {
            try {
                val genres = if (mediaType == "tv") {
                    tmdbApiService.getTvDetails(id).genres.orEmpty()
                } else {
                    tmdbApiService.getMovieDetails(id).genres.orEmpty()
                }
                for (g in genres) {
                    genreFreq[g.id] = (genreFreq[g.id] ?: 0) + 1
                }
            } catch (_: Exception) {
                // ignoruj pojedynczy błąd
            }
        }

        // 1. Pobierz tytuły z najczęstszych kategorii (gatunków) obejrzanych przez użytkownika
        val topGenreIds = genreFreq.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }

        if (topGenreIds.isNotEmpty()) {
            try {
                val genreQuery = topGenreIds.joinToString("|")
                val discovered = if (mediaType == "tv") {
                    tmdbApiService.discoverTvByGenres(genreIds = genreQuery)
                } else {
                    tmdbApiService.discoverMoviesByGenres(genreIds = genreQuery)
                }
                for (item in discovered.results) {
                    if (item.id !in excludedIds && localSeen.add(item.id)) {
                        collected.add(item.copy(mediaType = mediaType))
                    }
                }
            } catch (_: Exception) {
                // fallback do rekomendacji podobnych tytułów
            }
        }

        // 2. Uzupełnij bezpośrednimi rekomendacjami TMDB dla obejrzanych pozycji
        for (id in seedIds.take(2)) {
            if (collected.size >= 12) break
            try {
                val response = if (mediaType == "tv") {
                    tmdbApiService.getTvRecommendations(id)
                } else {
                    tmdbApiService.getMovieRecommendations(id)
                }
                for (item in response.results) {
                    if (item.id !in excludedIds && localSeen.add(item.id)) {
                        collected.add(item.copy(mediaType = mediaType))
                    }
                }
            } catch (_: Exception) {
                // ignoruj
            }
        }

        return collected.take(12)
    }
}
