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
     * Generuje propozycje filmów i seriali na bazie historii oglądania użytkownika.
     * Analizuje pozycje, które użytkownik oglądał, i odpytuje TMDB o rekomendacje,
     * wykluczając pozycje już zapisane w bibliotece.
     */
    suspend fun getRecommendations(): List<TmdbSearchResult> {
        try {
            val watchedRecords = watchRecordDao.getAllRecordsDirect()
            val mediaIds = watchedRecords.map { it.mediaId }.distinct()

            val recommendations = mutableListOf<TmdbSearchResult>()
            val existingIds = mediaIds.toMutableSet()

            if (mediaIds.isNotEmpty()) {
                // Pobieramy rekomendacje dla maksymalnie 3 najczęściej lub ostatnio oglądanych tytułów
                val targetIds = mediaIds.take(3)
                for (id in targetIds) {
                    val media = mediaDao.getMediaByIdDirect(id)
                    try {
                        val response = if (media?.mediaType == "tv") {
                            tmdbApiService.getTvRecommendations(id)
                        } else {
                            tmdbApiService.getMovieRecommendations(id)
                        }

                        for (item in response.results) {
                            if (!existingIds.contains(item.id)) {
                                recommendations.add(item)
                                existingIds.add(item.id)
                            }
                        }
                    } catch (_: Exception) {
                        // Ignoruj błędy pojedynczego zapytania
                    }
                }
            }

            // Jeśli użytkownik ma mało seansów lub API zwróciło mało wyników, uzupełniamy o trendy tygodnia TMDB
            if (recommendations.size < 6) {
                try {
                    val trending = tmdbApiService.getTrendingWeekly()
                    for (item in trending.results) {
                        if (!existingIds.contains(item.id)) {
                            recommendations.add(item)
                            existingIds.add(item.id)
                        }
                    }
                } catch (_: Exception) {
                    // brak sieci
                }
            }

            return recommendations.take(15)
        } catch (e: Exception) {
            return emptyList()
        }
    }
}
