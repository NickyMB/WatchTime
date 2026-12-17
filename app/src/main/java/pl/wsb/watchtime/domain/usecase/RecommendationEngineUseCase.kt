package pl.wsb.watchtime.domain.usecase

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private val movieCollectionIdCache = ConcurrentHashMap<Long, Long>() // -1L = brak kolekcji
    private val collectionPartsCache = ConcurrentHashMap<Long, List<TmdbSearchResult>>()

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
            val allMediaList = mediaDao.getAllMediaDirect()
            val mediaById = allMediaList.associateBy { it.id }
            val libraryIds = allMediaList.asSequence().filter { it.inLibrary }.map { it.id }.toSet()
            val excludedIds = (watchedIds + libraryIds + extraExcludedIds).toMutableSet()

            val watchedTv = mutableListOf<MediaEntity>()
            val watchedMovies = mutableListOf<MediaEntity>()
            for (id in watchedIds.sortedByDescending { watchCountByMedia[it] ?: 0 }) {
                val media = mediaById[id] ?: continue
                when (media.mediaType) {
                    "tv" -> watchedTv.add(media)
                    "movie" -> watchedMovies.add(media)
                }
            }

            // Zbieramy gatunki z oglądanych produkcji równolegle, aby NIGDY nie zablokować ulubionego gatunku użytkownika
            val watchedGenreIds = coroutineScope {
                (watchedTv.take(6) + watchedMovies.take(6))
                    .map { m -> async { getGenreIdsCached(m.id, m.mediaType) } }
                    .awaitAll()
                    .flatten()
                    .toSet()
            }

            // Blokujemy kategorię dopiero po 10 odrzuceniach (np. 10 horrorów) i tylko gdy użytkownik jej nie ogląda
            val hardBlockedGenres = dislikedGenreCounts.entries
                .filter { (gid, dislikes) -> dislikes >= 10 && gid !in watchedGenreIds }
                .map { it.key }
                .toSet()
            val withoutQuery = hardBlockedGenres.takeIf { it.isNotEmpty() }?.joinToString(",")

            // Filmy z biblioteki (chęć do obejrzenia) + obejrzane: sprawdzamy, czy należą do wieloczęściowych serii (kolekcji TMDB)
            val collectionSeedMovies = (
                watchedMovies +
                    allMediaList.filter { it.inLibrary && !it.isPaused && it.mediaType == "movie" }
                )
                .distinctBy { it.id }
                .take(15)

            val (tvRecs, rawMovieRecs, collectionRemainingParts) = coroutineScope {
                val tvDeferred = async {
                    buildRichRecommendations(
                        seeds = watchedTv.take(6),
                        mediaType = "tv",
                        excludedIds = excludedIds,
                        dislikedGenreCounts = dislikedGenreCounts,
                        blockedGenres = hardBlockedGenres,
                        page = page
                    )
                }
                val movieDeferred = async {
                    buildRichRecommendations(
                        seeds = watchedMovies.take(6),
                        mediaType = "movie",
                        excludedIds = excludedIds,
                        dislikedGenreCounts = dislikedGenreCounts,
                        blockedGenres = hardBlockedGenres,
                        page = page
                    )
                }
                val collectionDeferred = async {
                    if (page == 1 && collectionSeedMovies.isNotEmpty()) {
                        getRemainingCollectionParts(
                            seedMovies = collectionSeedMovies,
                            excludedIds = excludedIds
                        )
                    } else {
                        emptyList()
                    }
                }
                Triple(tvDeferred.await(), movieDeferred.await(), collectionDeferred.await())
            }

            // Pozostałe części serii (np. Shrek 2/3/4, Harry Potter 2..8, Diuna 2) trafiają na sam początek rekomendacji filmów!
            val movieRecs = (collectionRemainingParts + rawMovieRecs)
                .distinctBy { it.id }
                .take(18)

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

            // Gwarancja nieskończonych, wysokojakościowych nowych kart (równoległe dociąganie TV + Filmy)
            val needMoreTv = combined.count { it.effectiveMediaType == "tv" } < 8
            val needMoreMovies = combined.count { it.effectiveMediaType == "movie" } < 8
            if (needMoreTv || needMoreMovies) {
                val (popularTv, popularMovies) = coroutineScope {
                    val tvDef = async {
                        if (needMoreTv) {
                            try {
                                tmdbApiService.discoverTvByGenres(
                                    genreIds = null,
                                    withoutGenres = withoutQuery,
                                    voteCountGte = 150,
                                    voteAverageGte = 6.5,
                                    page = page
                                ).results
                            } catch (_: Exception) {
                                emptyList()
                            }
                        } else emptyList()
                    }
                    val movieDef = async {
                        if (needMoreMovies) {
                            try {
                                tmdbApiService.discoverMoviesByGenres(
                                    genreIds = null,
                                    withoutGenres = withoutQuery,
                                    voteCountGte = 200,
                                    voteAverageGte = 6.5,
                                    page = page
                                ).results
                            } catch (_: Exception) {
                                emptyList()
                            }
                        } else emptyList()
                    }
                    tvDef.await() to movieDef.await()
                }
                for (item in popularTv) {
                    if (!item.posterPath.isNullOrBlank() &&
                        item.id !in excludedIds &&
                        item.genreIds.orEmpty().none { it in hardBlockedGenres } &&
                        seenIds.add(item.id)
                    ) {
                        combined.add(item.copy(mediaType = "tv"))
                    }
                }
                for (item in popularMovies) {
                    if (!item.posterPath.isNullOrBlank() &&
                        item.id !in excludedIds &&
                        item.genreIds.orEmpty().none { it in hardBlockedGenres } &&
                        seenIds.add(item.id)
                    ) {
                        combined.add(item.copy(mediaType = "movie"))
                    }
                }
            }

            // Ostateczny bezpiecznik: jeśli wszystkie filtry wyzerowały wynik, pobierz popularne bez without_genres
            if (combined.size < 4) {
                try {
                    val (fallbackTv, fallbackMovies) = coroutineScope {
                        val tvDef = async {
                            try { tmdbApiService.discoverTvByGenres(genreIds = null, withoutGenres = null, page = page).results } catch (_: Exception) { emptyList() }
                        }
                        val movieDef = async {
                            try { tmdbApiService.discoverMoviesByGenres(genreIds = null, withoutGenres = null, page = page).results } catch (_: Exception) { emptyList() }
                        }
                        tvDef.await() to movieDef.await()
                    }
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

            val mediaById = mediaDao.getAllMediaDirect().associateBy { it.id }
            val recordsByMedia = watchedRecords.groupBy { it.mediaId }
            val watchedMediaList = recordsByMedia.entries
                .sortedByDescending { (_, recs) -> recs.sumOf { it.durationMinutes } }
                .mapNotNull { (id, recs) ->
                    mediaById[id]?.let { Triple(it, recs.size, recs.sumOf { r -> r.durationMinutes }) }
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

            // 2. Aktorzy, wykonawcy/twórcy oraz wydawcy/studia (równoległe pobieranie metadanych dla top 10 tytułów)
            val actorMap = mutableMapOf<Long, WatchedPersonStats>()
            val creatorMap = mutableMapOf<Long, WatchedPersonStats>()
            val publisherWeights = mutableMapOf<String, Int>()
            val keyJobs = setOf(
                "Director", "Creator", "Executive Producer", "Showrunner",
                "Original Music Composer", "Composer", "Writer", "Screenplay"
            )

            data class MediaMetadataBundle(
                val weight: Int,
                val publishers: List<String>,
                val credits: TmdbTvCreditsResponse?,
                val tvCreators: List<TmdbCreator>
            )

            val metadataBundles = coroutineScope {
                watchedMediaList.take(10).map { (media, count, _) ->
                    async {
                        val weight = (1 + (count / 6).coerceAtMost(3))
                        val pubDef = async { getPublishersCached(media.id, media.mediaType) }
                        val credDef = async { getCreditsCached(media.id, media.mediaType) }
                        val publishers = pubDef.await()
                        val credits = credDef.await()
                        // getPublishersCached już wypełnił tvCreatorsCache dla seriali (zero duplikatu HTTP!)
                        val tvCreators = if (media.mediaType == "tv") getTvCreatorsCached(media.id) else emptyList()
                        MediaMetadataBundle(weight, publishers, credits, tvCreators)
                    }
                }.awaitAll()
            }

            for (bundle in metadataBundles) {
                val weight = bundle.weight
                for (pub in bundle.publishers) {
                    publisherWeights[pub] = (publisherWeights[pub] ?: 0) + weight
                }
                val credits = bundle.credits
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

                bundle.tvCreators.forEach { creator ->
                    if (creator.name.isNotBlank()) {
                        val entry = creatorMap.getOrPut(creator.id) {
                            WatchedPersonStats(creator.id, creator.name)
                        }
                        entry.weight += weight + 1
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
        val keyJobs = setOf("Director", "Creator", "Executive Producer", "Showrunner", "Original Music Composer", "Writer")

        // Równoległe pobieranie gatunków, obsady i twórców dla wszystkich seedów
        val seedDetails = coroutineScope {
            seeds.map { media ->
                async {
                    val gDef = async { getGenreIdsCached(media.id, mediaType) }
                    val cDef = async { getCreditsCached(media.id, mediaType) }
                    val gIds = gDef.await()
                    val credits = cDef.await()
                    val tvCreators = if (mediaType == "tv") getTvCreatorsCached(media.id) else emptyList()
                    Triple(gIds, credits, tvCreators)
                }
            }.awaitAll()
        }

        for ((gIds, credits, tvCreators) in seedDetails) {
            for (gid in gIds) {
                genreFreq[gid] = (genreFreq[gid] ?: 0) + 1
            }

            credits?.cast.orEmpty()
                .sortedBy { it.order ?: 999 }
                .take(4)
                .forEach { member ->
                    val entry = actorScores.getOrPut(member.id) { WatchedPersonStats(member.id, member.name) }
                    entry.weight += 1
                }

            credits?.crew.orEmpty()
                .filter { it.job in keyJobs }
                .distinctBy { it.id }
                .take(3)
                .forEach { crew ->
                    val entry = creatorScores.getOrPut(crew.id) { WatchedPersonStats(crew.id, crew.name) }
                    entry.weight += 1
                }

            tvCreators.forEach { c ->
                val entry = creatorScores.getOrPut(c.id) { WatchedPersonStats(c.id, c.name) }
                entry.weight += 2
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

        val topPeopleIds = if (page == 1) {
            (
                actorScores.values.sortedByDescending { it.weight }.take(3).map { it.id } +
                    creatorScores.values.sortedByDescending { it.weight }.take(2).map { it.id }
                ).distinct()
        } else emptyList()

        val topGenreIds = genreFreq.entries
            .filter { it.key !in blockedGenres }
            .sortedByDescending { it.value - (dislikedGenreCounts[it.key] ?: 0) }
            .take(3)
            .map { it.key }
        val withoutQuery = blockedGenres.takeIf { it.isNotEmpty() }?.joinToString(",")

        // Równoległe wykonanie: A (aktorzy/twórcy) + B (discover AND & OR) + C (collaborative filtering dla top 4 seedów)
        val fetchedBatches: List<Pair<List<TmdbSearchResult>, Double>> = coroutineScope {
            val peopleJobs = topPeopleIds.map { personId ->
                async {
                    val titles = try {
                        val combined = tmdbApiService.getPersonCombinedCredits(personId)
                        (combined.cast + combined.crew)
                            .filter { it.effectiveMediaType == mediaType && it.id !in excludedIds }
                            .distinctBy { it.id }
                            .sortedByDescending { it.voteAverage ?: 0.0 }
                            .take(6)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    titles to 4.5
                }
            }

            val strictAndJob = async {
                val list = if (topGenreIds.size >= 2) {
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
                        strictDiscovered.results.take(14)
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                list to 5.0
            }

            val broadOrJob = async {
                val list = if (topGenreIds.isNotEmpty()) {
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
                        discovered.results.take(14)
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                list to 3.2
            }

            val collabJobs = seeds.take(4).mapIndexed { seedIdx, media ->
                async {
                    val seedWeight = (4.2 - seedIdx * 0.5).coerceAtLeast(2.2)
                    val list = try {
                        val response = if (mediaType == "tv") {
                            tmdbApiService.getTvRecommendations(media.id, page = page)
                        } else {
                            tmdbApiService.getMovieRecommendations(media.id, page = page)
                        }
                        response.results.take(10).filter { (it.voteAverage ?: 0.0) >= 6.0 }
                    } catch (_: Exception) {
                        emptyList()
                    }
                    list to seedWeight
                }
            }

            (peopleJobs + listOf(strictAndJob, broadOrJob) + collabJobs).awaitAll()
        }

        for ((items, bonus) in fetchedBatches) {
            for (item in items) {
                addCandidate(item, bonus)
            }
        }

        return candidateScores.values
            .sortedByDescending { it.second }
            .map { it.first }
            .take(14)
    }

    private suspend fun getRemainingCollectionParts(
        seedMovies: List<MediaEntity>,
        excludedIds: Set<Long>
    ): List<TmdbSearchResult> {
        return try {
            val collectionIds = coroutineScope {
                seedMovies.map { movie ->
                    async { getMovieCollectionIdCached(movie.id) }
                }.awaitAll()
            }.filter { it > 0L }.distinct()

            if (collectionIds.isEmpty()) return emptyList()

            val allParts = coroutineScope {
                collectionIds.map { colId ->
                    async { getCollectionPartsCached(colId) }
                }.awaitAll()
            }.flatten()

            allParts
                .filter { part ->
                    part.id !in excludedIds && !part.posterPath.isNullOrBlank()
                }
                .distinctBy { it.id }
                .map { it.copy(mediaType = "movie") }
                .take(12)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun getMovieCollectionIdCached(movieId: Long): Long {
        movieCollectionIdCache[movieId]?.let { return it }
        return try {
            val details = tmdbApiService.getMovieDetails(movieId)
            val colId = details.belongsToCollection?.id ?: -1L
            movieCollectionIdCache[movieId] = colId
            val gIds = details.genres.orEmpty().map { it.id }
            if (gIds.isNotEmpty()) genreIdsCache["movie_$movieId"] = gIds
            colId
        } catch (_: Exception) {
            -1L
        }
    }

    private suspend fun getCollectionPartsCached(collectionId: Long): List<TmdbSearchResult> {
        collectionPartsCache[collectionId]?.let { return it }
        return try {
            val parts = tmdbApiService.getMovieCollection(collectionId).parts
                .sortedBy { it.releaseDate?.takeIf { d -> d.isNotBlank() } ?: "9999-99-99" }
            collectionPartsCache[collectionId] = parts
            parts
        } catch (_: Exception) {
            emptyList()
        }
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
