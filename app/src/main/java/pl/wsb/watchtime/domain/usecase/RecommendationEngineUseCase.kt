package pl.wsb.watchtime.domain.usecase

import pl.wsb.watchtime.data.local.dao.MediaDao
import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.data.local.entity.MediaEntity
import pl.wsb.watchtime.data.remote.TmdbApiService
import pl.wsb.watchtime.data.remote.model.TmdbCreator
import pl.wsb.watchtime.data.remote.model.TmdbSearchResult
import pl.wsb.watchtime.data.remote.model.TmdbTvCreditsResponse
import pl.wsb.watchtime.domain.model.PieSliceItem
import pl.wsb.watchtime.domain.model.ViewerTasteProfile
import pl.wsb.watchtime.domain.model.YearWatchedMediaItem
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class RecommendationEngineUseCase(
    private val mediaDao: MediaDao,
    private val watchRecordDao: WatchRecordDao,
    private val tmdbApiService: TmdbApiService
) {
    private val creditsCache = ConcurrentHashMap<String, TmdbTvCreditsResponse>()
    private val tvCreatorsCache = ConcurrentHashMap<Long, List<TmdbCreator>>()
    private val genreIdsCache = ConcurrentHashMap<String, List<Int>>()
    private val publishersCache = ConcurrentHashMap<String, List<String>>()

    private data class WatchedPersonStats(
        val id: Long,
        val name: String,
        var weight: Int = 0
    )

    /**
     * Generuje propozycje seriali i filmów na bazie podobnych tematyk (gatunków),
     * aktorów oraz wykonawców/twórców z już obejrzanych tytułów.
     * Uwzględnia negatywny feedback (swipe w lewo / „Nie proponuj”):
     * kategorie wielokrotnie odrzucane są obniżane w rankingu, a po przekroczeniu progu całkowicie blokowane.
     */
    suspend fun getRecommendations(
        extraExcludedIds: Set<Long> = emptySet(),
        dislikedGenreCounts: Map<Int, Int> = emptyMap(),
        page: Int = 1
    ): List<TmdbSearchResult> {
        return try {
            val watchedRecords = watchRecordDao.getAllRecordsDirect()
            val watchCountByMedia = watchedRecords.groupingBy { it.mediaId }.eachCount()
            val watchedIds = watchCountByMedia.keys
            val libraryIds = mediaDao.getLibraryMediaDirect().map { it.id }.toSet()
            val excludedIds = (watchedIds + libraryIds + extraExcludedIds).toMutableSet()

            val watchedTv = mutableListOf<MediaEntity>()
            val watchedMovies = mutableListOf<MediaEntity>()
            for (id in watchedIds.sortedByDescending { watchCountByMedia[it] ?: 0 }) {
                val media = mediaDao.getMediaByIdDirect(id) ?: continue
                when (media.mediaType) {
                    "tv" -> watchedTv.add(media)
                    "movie" -> watchedMovies.add(media)
                }
            }

            // Zbieramy gatunki z oglądanych produkcji, aby NIGDY nie zablokować ulubionego gatunku użytkownika
            val watchedGenreIds = mutableSetOf<Int>()
            for (m in (watchedTv.take(6) + watchedMovies.take(6))) {
                watchedGenreIds.addAll(getGenreIdsCached(m.id, m.mediaType))
            }

            // Blokujemy kategorię dopiero po 10 odrzuceniach (np. 10 horrorów) i tylko gdy użytkownik jej nie ogląda
            val hardBlockedGenres = dislikedGenreCounts.entries
                .filter { (gid, dislikes) -> dislikes >= 10 && gid !in watchedGenreIds }
                .map { it.key }
                .toSet()
            val withoutQuery = hardBlockedGenres.takeIf { it.isNotEmpty() }?.joinToString(",")

            val tvRecs = buildRichRecommendations(
                seeds = watchedTv.take(6),
                mediaType = "tv",
                excludedIds = excludedIds,
                dislikedGenreCounts = dislikedGenreCounts,
                blockedGenres = hardBlockedGenres,
                page = page
            )
            val movieRecs = buildRichRecommendations(
                seeds = watchedMovies.take(6),
                mediaType = "movie",
                excludedIds = excludedIds,
                dislikedGenreCounts = dislikedGenreCounts,
                blockedGenres = hardBlockedGenres,
                page = page
            )

            // Zawsze dociągaj kolejne strony (przeplatając Seriale i Filmy, aby w trybie „Oba” był idealny balans)
            val combined = mutableListOf<TmdbSearchResult>()
            val maxPair = maxOf(tvRecs.size, movieRecs.size)
            for (i in 0 until maxPair) {
                if (i < tvRecs.size) combined.add(tvRecs[i])
                if (i < movieRecs.size) combined.add(movieRecs[i])
            }
            val seenIds = combined.map { it.id }.toMutableSet()

            if (combined.size < 16) {
                try {
                    val trending = tmdbApiService.getTrendingWeekly(page = page).results
                    for (item in trending) {
                        val type = item.effectiveMediaType
                        val hasBlockedGenre = item.genreIds.orEmpty().any { it in hardBlockedGenres }
                        if ((type == "tv" || type == "movie") &&
                            !hasBlockedGenre &&
                            (item.voteAverage ?: 0.0) >= 6.2 &&
                            !item.posterPath.isNullOrBlank() &&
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

            // Gwarancja nieskończonych, wysokojakościowych nowych kart (vote_count >= 150, vote_average >= 6.5)
            if (combined.count { it.effectiveMediaType == "tv" } < 8) {
                try {
                    val popularTv = tmdbApiService.discoverTvByGenres(
                        genreIds = null,
                        withoutGenres = withoutQuery,
                        voteCountGte = 150,
                        voteAverageGte = 6.5,
                        page = page
                    ).results
                    for (item in popularTv) {
                        if (!item.posterPath.isNullOrBlank() &&
                            item.id !in excludedIds &&
                            item.genreIds.orEmpty().none { it in hardBlockedGenres } &&
                            seenIds.add(item.id)
                        ) {
                            combined.add(item.copy(mediaType = "tv"))
                        }
                    }
                } catch (_: Exception) {
                    // offline
                }
            }

            if (combined.count { it.effectiveMediaType == "movie" } < 8) {
                try {
                    val popularMovies = tmdbApiService.discoverMoviesByGenres(
                        genreIds = null,
                        withoutGenres = withoutQuery,
                        voteCountGte = 200,
                        voteAverageGte = 6.5,
                        page = page
                    ).results
                    for (item in popularMovies) {
                        if (!item.posterPath.isNullOrBlank() &&
                            item.id !in excludedIds &&
                            item.genreIds.orEmpty().none { it in hardBlockedGenres } &&
                            seenIds.add(item.id)
                        ) {
                            combined.add(item.copy(mediaType = "movie"))
                        }
                    }
                } catch (_: Exception) {
                    // offline
                }
            }

            // Ostateczny bezpiecznik: jeśli wszystkie filtry wyzerowały wynik, pobierz popularne bez without_genres
            // (z poszanowaniem wykluczonych ID) i posortuj najmniej odrzucane na początek
            if (combined.size < 4) {
                try {
                    val fallbackTv = tmdbApiService.discoverTvByGenres(genreIds = null, withoutGenres = null, page = page).results
                    val fallbackMovies = tmdbApiService.discoverMoviesByGenres(genreIds = null, withoutGenres = null, page = page).results
                    val fallbacks = (
                        fallbackTv.map { it.copy(mediaType = "tv") } +
                            fallbackMovies.map { it.copy(mediaType = "movie") }
                        )
                        .filter { !it.posterPath.isNullOrBlank() && it.id !in excludedIds && seenIds.add(it.id) }
                        .sortedBy { item -> item.genreIds.orEmpty().sumOf { dislikedGenreCounts[it] ?: 0 } }
                    combined.addAll(fallbacks)
                } catch (_: Exception) {
                    // offline
                }
            }

            combined.filter { item -> item.id !in excludedIds }.take(32)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Buduje profil widza na podstawie obejrzanych seriali i filmów (dla wszystkich lat lub wybranego roku):
     * rozkład tematyk (gatunków), najczęstszych aktorów, wykonawców/twórców, wydawców, listę tytułów w okresie oraz sugerowany wiek.
     */
    suspend fun buildTasteProfile(selectedYear: Int? = null): ViewerTasteProfile {
        return try {
            val allRecords = watchRecordDao.getAllRecordsDirect()
            if (allRecords.isEmpty()) {
                return ViewerTasteProfile()
            }

            val cal = Calendar.getInstance()
            val availableYears = allRecords
                .map { rec ->
                    cal.timeInMillis = rec.watchedAt
                    cal.get(Calendar.YEAR)
                }
                .distinct()
                .sortedDescending()

            val effectiveYear = selectedYear?.takeIf { it in availableYears }
            val watchedRecords = if (effectiveYear != null) {
                allRecords.filter { rec ->
                    cal.timeInMillis = rec.watchedAt
                    cal.get(Calendar.YEAR) == effectiveYear
                }
            } else {
                allRecords
            }

            if (watchedRecords.isEmpty()) {
                return ViewerTasteProfile(
                    availableYears = availableYears,
                    selectedYear = effectiveYear
                )
            }

            val recordsByMedia = watchedRecords.groupBy { it.mediaId }
            val watchedMediaList = recordsByMedia.entries
                .sortedByDescending { (_, recs) -> recs.sumOf { it.durationMinutes } }
                .mapNotNull { (id, recs) ->
                    mediaDao.getMediaByIdDirect(id)?.let { Triple(it, recs.size, recs.sumOf { r -> r.durationMinutes }) }
                }

            if (watchedMediaList.isEmpty()) {
                return ViewerTasteProfile(
                    availableYears = availableYears,
                    selectedYear = effectiveYear
                )
            }

            // Lista oglądanych seriali i filmów w wybranym roku / okresie
            val watchedTitlesInPeriod = watchedMediaList.map { (media, count, minutes) ->
                YearWatchedMediaItem(
                    id = media.id,
                    title = media.title,
                    mediaType = media.mediaType,
                    posterPath = media.posterPath,
                    watchCount = count,
                    totalMinutes = minutes
                )
            }

            // 1. Tematyki (gatunki) ważone liczbą obejrzeń (z łagodnym limitem, by 1 bardzo długi serial nie zdominował 100%)
            val genreWeights = mutableMapOf<String, Int>()
            val releaseYears = mutableListOf<Pair<Int, Int>>() // (rok, waga)

            for ((media, count, _) in watchedMediaList) {
                val weight = (1 + (count / 4).coerceAtMost(5))
                val genres = media.genres
                    .split(",", "/", "&")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                for (g in genres) {
                    genreWeights[g] = (genreWeights[g] ?: 0) + weight
                }
                val year = media.releaseDate.take(4).toIntOrNull()
                if (year != null && year in 1920..2030) {
                    releaseYears.add(year to weight)
                }
            }

            // 2. Aktorzy, wykonawcy/twórcy oraz wydawcy/studia (Netflix, Sony, HBO, Disney+, Warner Bros. itp.)
            val actorMap = mutableMapOf<Long, WatchedPersonStats>()
            val creatorMap = mutableMapOf<Long, WatchedPersonStats>()
            val publisherWeights = mutableMapOf<String, Int>()

            for ((media, count, _) in watchedMediaList.take(10)) {
                val weight = (1 + (count / 6).coerceAtMost(3))
                val publishers = getPublishersCached(media.id, media.mediaType)
                for (pub in publishers) {
                    publisherWeights[pub] = (publisherWeights[pub] ?: 0) + weight
                }
                val credits = getCreditsCached(media.id, media.mediaType)
                if (credits != null) {
                    credits.cast.orEmpty()
                        .sortedBy { it.order ?: 999 }
                        .take(5)
                        .forEach { member ->
                            if (member.name.isNotBlank()) {
                                val entry = actorMap.getOrPut(member.id) {
                                    WatchedPersonStats(member.id, member.name)
                                }
                                entry.weight += weight
                            }
                        }

                    val keyJobs = setOf(
                        "Director", "Creator", "Executive Producer", "Showrunner",
                        "Original Music Composer", "Composer", "Writer", "Screenplay"
                    )
                    credits.crew.orEmpty()
                        .filter { it.job in keyJobs }
                        .distinctBy { it.id }
                        .take(5)
                        .forEach { crew ->
                            if (crew.name.isNotBlank()) {
                                val entry = creatorMap.getOrPut(crew.id) {
                                    WatchedPersonStats(crew.id, crew.name)
                                }
                                entry.weight += weight
                            }
                        }
                }

                if (media.mediaType == "tv") {
                    getTvCreatorsCached(media.id).forEach { creator ->
                        if (creator.name.isNotBlank()) {
                            val entry = creatorMap.getOrPut(creator.id) {
                                WatchedPersonStats(creator.id, creator.name)
                            }
                            entry.weight += weight + 1
                        }
                    }
                }
            }

            val genreSlices = toPieSlices(genreWeights)
            val actorSlices = toPieSlices(actorMap.values.associate { it.name to it.weight })
            val creatorSlices = toPieSlices(creatorMap.values.associate { it.name to it.weight })
            val publisherSlices = toPieSlices(publisherWeights)

            val (estimatedAge, ageRangeLabel, ageExplanation) = estimateViewerAge(
                genreWeights = genreWeights,
                releaseYears = releaseYears
            )

            ViewerTasteProfile(
                genreSlices = genreSlices,
                actorSlices = actorSlices,
                creatorSlices = creatorSlices,
                publisherSlices = publisherSlices,
                availableYears = availableYears,
                selectedYear = effectiveYear,
                watchedTitlesInPeriod = watchedTitlesInPeriod,
                estimatedAge = estimatedAge,
                ageRangeLabel = ageRangeLabel,
                ageExplanation = ageExplanation,
                isLoading = false
            )
        } catch (_: Exception) {
            ViewerTasteProfile()
        }
    }

    private suspend fun buildRichRecommendations(
        seeds: List<MediaEntity>,
        mediaType: String,
        excludedIds: Set<Long>,
        dislikedGenreCounts: Map<Int, Int> = emptyMap(),
        blockedGenres: Set<Int> = emptySet(),
        page: Int = 1
    ): List<TmdbSearchResult> {
        if (seeds.isEmpty()) return emptyList()

        val genreFreq = mutableMapOf<Int, Int>()
        val actorScores = mutableMapOf<Long, WatchedPersonStats>()
        val creatorScores = mutableMapOf<Long, WatchedPersonStats>()

        for (media in seeds) {
            // 1. Gatunki
            val gIds = getGenreIdsCached(media.id, mediaType)
            for (gid in gIds) {
                genreFreq[gid] = (genreFreq[gid] ?: 0) + 1
            }

            // 2. Aktorzy i twórcy/wykonawcy
            val credits = getCreditsCached(media.id, mediaType)
            credits?.cast.orEmpty()
                .sortedBy { it.order ?: 999 }
                .take(4)
                .forEach { member ->
                    val entry = actorScores.getOrPut(member.id) { WatchedPersonStats(member.id, member.name) }
                    entry.weight += 1
                }

            val keyJobs = setOf("Director", "Creator", "Executive Producer", "Showrunner", "Original Music Composer", "Writer")
            credits?.crew.orEmpty()
                .filter { it.job in keyJobs }
                .distinctBy { it.id }
                .take(3)
                .forEach { crew ->
                    val entry = creatorScores.getOrPut(crew.id) { WatchedPersonStats(crew.id, crew.name) }
                    entry.weight += 1
                }

            if (mediaType == "tv") {
                getTvCreatorsCached(media.id).forEach { c ->
                    val entry = creatorScores.getOrPut(c.id) { WatchedPersonStats(c.id, c.name) }
                    entry.weight += 2
                }
            }
        }

        // Kandydaci z punktacją (wyżej = pasuje do wielu sygnałów: aktor/wykonawca + oglądane tematyki; niżej = odrzucane tematyki)
        val candidateScores = linkedMapOf<Long, Pair<TmdbSearchResult, Double>>()

        fun addCandidate(item: TmdbSearchResult, bonus: Double) {
            if (item.id in excludedIds) return
            if (item.posterPath.isNullOrBlank()) return
            val itemGenres = item.genreIds.orEmpty()
            if (itemGenres.any { it in blockedGenres }) return

            val normalized = item.copy(mediaType = mediaType)
            val ratingBonus = (item.voteAverage ?: 6.0) * 0.4
            val watchedGenreBonus = itemGenres.count { it in genreFreq } * 2.0
            val dislikePenalty = itemGenres.sumOf { dislikedGenreCounts[it] ?: 0 } * 1.5
            val totalBonus = bonus + ratingBonus + watchedGenreBonus - dislikePenalty

            val existing = candidateScores[item.id]
            if (existing == null) {
                candidateScores[item.id] = normalized to totalBonus
            } else {
                candidateScores[item.id] = existing.first to (existing.second + bonus)
            }
        }

        // A. Rekomendacje na bazie ulubionych aktorów i wykonawców/twórców (tylko na stronie 1 – na kolejnych stronach paginujemy discover)
        if (page == 1) {
            val topPeopleIds = (
                actorScores.values.sortedByDescending { it.weight }.take(3).map { it.id } +
                    creatorScores.values.sortedByDescending { it.weight }.take(2).map { it.id }
                ).distinct()

            for (personId in topPeopleIds) {
                try {
                    val combined = tmdbApiService.getPersonCombinedCredits(personId)
                    val personTitles = (combined.cast + combined.crew)
                        .filter { it.effectiveMediaType == mediaType && it.id !in excludedIds }
                        .distinctBy { it.id }
                        .sortedByDescending { it.voteAverage ?: 0.0 }
                        .take(6)
                    for (item in personTitles) {
                        addCandidate(item, bonus = 4.5)
                    }
                } catch (_: Exception) {
                    // ignoruj pojedynczy błąd
                }
            }
        }

        // B. Rekomendacje na bazie najczęstszych tematyk:
        //    1) Najpierw dokładne trafienie (AND: oba główne gatunki naraz, np. Animacja + Komedia) z progiem jakości!
        //    2) Następnie szersze dopasowanie (OR) z progiem jakości i bez zablokowanych gatunków.
        val topGenreIds = genreFreq.entries
            .filter { it.key !in blockedGenres }
            .sortedByDescending { it.value - (dislikedGenreCounts[it.key] ?: 0) }
            .take(3)
            .map { it.key }

        val withoutQuery = blockedGenres.takeIf { it.isNotEmpty() }?.joinToString(",")
        if (topGenreIds.size >= 2) {
            try {
                val strictAndQuery = topGenreIds.take(2).joinToString(",")
                val strictDiscovered = if (mediaType == "tv") {
                    tmdbApiService.discoverTvByGenres(
                        genreIds = strictAndQuery,
                        withoutGenres = withoutQuery,
                        voteCountGte = 120,
                        voteAverageGte = 6.6,
                        page = page
                    )
                } else {
                    tmdbApiService.discoverMoviesByGenres(
                        genreIds = strictAndQuery,
                        withoutGenres = withoutQuery,
                        voteCountGte = 150,
                        voteAverageGte = 6.6,
                        page = page
                    )
                }
                for (item in strictDiscovered.results.take(14)) {
                    addCandidate(item, bonus = 5.0)
                }
            } catch (_: Exception) {
                // fallback do szerszego OR
            }
        }

        if (topGenreIds.isNotEmpty()) {
            try {
                val genreQuery = topGenreIds.joinToString("|")
                val discovered = if (mediaType == "tv") {
                    tmdbApiService.discoverTvByGenres(
                        genreIds = genreQuery,
                        withoutGenres = withoutQuery,
                        voteCountGte = 150,
                        voteAverageGte = 6.5,
                        page = page
                    )
                } else {
                    tmdbApiService.discoverMoviesByGenres(
                        genreIds = genreQuery,
                        withoutGenres = withoutQuery,
                        voteCountGte = 200,
                        voteAverageGte = 6.5,
                        page = page
                    )
                }
                for (item in discovered.results.take(14)) {
                    addCandidate(item, bonus = 3.2)
                }
            } catch (_: Exception) {
                // fallback
            }
        }

        // C. Bezpośrednie rekomendacje TMDB (collaborative filtering) dla 4 najczęściej oglądanych tytułów!
        for ((seedIdx, media) in seeds.take(4).withIndex()) {
            try {
                val response = if (mediaType == "tv") {
                    tmdbApiService.getTvRecommendations(media.id, page = page)
                } else {
                    tmdbApiService.getMovieRecommendations(media.id, page = page)
                }
                val seedWeight = (4.2 - seedIdx * 0.5).coerceAtLeast(2.2)
                for (item in response.results.take(10)) {
                    if ((item.voteAverage ?: 0.0) >= 6.0) {
                        addCandidate(item, bonus = seedWeight)
                    }
                }
            } catch (_: Exception) {
                // ignoruj
            }
        }

        return candidateScores.values
            .sortedByDescending { it.second }
            .map { it.first }
            .take(14)
    }

    private suspend fun getCreditsCached(mediaId: Long, mediaType: String): TmdbTvCreditsResponse? {
        val key = "${mediaType}_$mediaId"
        creditsCache[key]?.let { return it }
        return try {
            val res = if (mediaType == "tv") {
                tmdbApiService.getTvCredits(mediaId)
            } else {
                tmdbApiService.getMovieCredits(mediaId)
            }
            creditsCache[key] = res
            res
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun getTvCreatorsCached(tvId: Long): List<TmdbCreator> {
        tvCreatorsCache[tvId]?.let { return it }
        return try {
            val details = tmdbApiService.getTvDetails(tvId)
            val creators = details.createdBy.orEmpty()
            tvCreatorsCache[tvId] = creators
            val gIds = details.genres.orEmpty().map { it.id }
            if (gIds.isNotEmpty()) genreIdsCache["tv_$tvId"] = gIds
            creators
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun getPublishersCached(mediaId: Long, mediaType: String): List<String> {
        val key = "${mediaType}_$mediaId"
        publishersCache[key]?.let { return it }
        return try {
            val names = if (mediaType == "tv") {
                val details = tmdbApiService.getTvDetails(mediaId)
                tvCreatorsCache[mediaId] = details.createdBy.orEmpty()
                val gIds = details.genres.orEmpty().map { it.id }
                if (gIds.isNotEmpty()) genreIdsCache[key] = gIds
                (details.networks.orEmpty().map { it.name } +
                    details.productionCompanies.orEmpty().map { it.name })
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(3)
            } else {
                val details = tmdbApiService.getMovieDetails(mediaId)
                val gIds = details.genres.orEmpty().map { it.id }
                if (gIds.isNotEmpty()) genreIdsCache[key] = gIds
                details.productionCompanies.orEmpty()
                    .map { it.name.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(3)
            }
            publishersCache[key] = names
            names
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun getGenreIdsCached(mediaId: Long, mediaType: String): List<Int> {
        val key = "${mediaType}_$mediaId"
        genreIdsCache[key]?.let { return it }
        return try {
            val ids = if (mediaType == "tv") {
                val details = tmdbApiService.getTvDetails(mediaId)
                tvCreatorsCache[mediaId] = details.createdBy.orEmpty()
                details.genres.orEmpty().map { it.id }
            } else {
                tmdbApiService.getMovieDetails(mediaId).genres.orEmpty().map { it.id }
            }
            genreIdsCache[key] = ids
            ids
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun toPieSlices(weights: Map<String, Int>, maxSlices: Int = 6): List<PieSliceItem> {
        if (weights.isEmpty()) return emptyList()
        val sorted = weights.entries.sortedByDescending { it.value }
        val top = sorted.take(maxSlices)
        val restSum = sorted.drop(maxSlices).sumOf { it.value }
        val combined = if (restSum > 0) {
            top.map { it.key to it.value } + ("Inne" to restSum)
        } else {
            top.map { it.key to it.value }
        }
        val total = combined.sumOf { it.second }.coerceAtLeast(1)
        return combined.map { (label, count) ->
            PieSliceItem(
                label = label,
                count = count,
                sharePercent = (count.toFloat() / total.toFloat()) * 100f
            )
        }
    }

    private fun estimateViewerAge(
        genreWeights: Map<String, Int>,
        releaseYears: List<Pair<Int, Int>>
    ): Triple<Int?, String, String> {
        if (genreWeights.isEmpty() && releaseYears.isEmpty()) {
            return Triple(null, "", "")
        }

        // Szacowany środek demograficzny dla najpopularniejszych gatunków (PL i EN)
        var weightedAgeSum = 0.0
        var totalGenreWeight = 0.0

        for ((rawGenre, weight) in genreWeights) {
            val g = rawGenre.lowercase()
            val genreAge = when {
                "kids" in g || "dzieci" in g -> 14.0
                "family" in g || "familij" in g -> 18.0
                "anim" in g -> 21.0
                "fantasy" in g || "przygod" in g || "adventure" in g -> 23.0
                "horror" in g -> 23.0
                "komedi" in g || "comedy" in g -> 25.0
                "romans" in g || "romance" in g -> 25.0
                "akcj" in g || "action" in g -> 26.0
                "sci-fi" in g || "science" in g -> 27.0
                "muzycz" in g || "music" in g -> 26.0
                "tajemnic" in g || "mystery" in g -> 30.0
                "thriller" in g -> 31.0
                "krymin" in g || "crime" in g -> 33.0
                "dramat" in g || "drama" in g -> 34.0
                "dokument" in g || "documentary" in g -> 37.0
                "wojen" in g || "war" in g -> 38.0
                "histor" in g -> 39.0
                "western" in g -> 42.0
                else -> 27.0
            }
            weightedAgeSum += genreAge * weight
            totalGenreWeight += weight
        }

        var estimated = if (totalGenreWeight > 0) weightedAgeSum / totalGenreWeight else 26.0

        // Korekta za rocznik oglądanych produkcji (efekt nostalgii)
        val avgYear = if (releaseYears.isNotEmpty()) {
            val ySum = releaseYears.sumOf { it.first.toLong() * it.second }
            val wSum = releaseYears.sumOf { it.second }.coerceAtLeast(1)
            (ySum / wSum).toInt()
        } else null

        if (avgYear != null) {
            val eraAdjustment = when {
                avgYear < 1995 -> 7.0
                avgYear < 2005 -> 4.0
                avgYear < 2013 -> 2.0
                avgYear >= 2022 -> -2.0
                else -> 0.0
            }
            estimated += eraAdjustment
        }

        val finalAge = estimated.roundToInt().coerceIn(14, 65)
        val low = (finalAge - 2).coerceAtLeast(13)
        val high = (finalAge + 3).coerceAtMost(70)
        val rangeLabel = "$low–$high lat"

        val topGenresText = genreWeights.entries
            .sortedByDescending { it.value }
            .take(2)
            .joinToString(", ") { it.key }

        val explanation = buildString {
            append("Szacowane na podstawie Twoich ulubionych tematyk")
            if (topGenresText.isNotBlank()) {
                append(" ($topGenresText)")
            }
            if (avgYear != null) {
                append(" oraz średniego rocznika produkcji ($avgYear)")
            }
            append(".")
        }

        return Triple(finalAge, rangeLabel, explanation)
    }
}
