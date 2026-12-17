package pl.wsb.watchtime.data.remote.model

import com.google.gson.annotations.SerializedName

// Odpowiedź wyszukiwania Multi-Search
data class TmdbSearchResponse(
    val page: Int,
    val results: List<TmdbSearchResult>,
    @SerializedName("total_results") val totalResults: Int,
    @SerializedName("total_pages") val totalPages: Int
)

data class TmdbSearchResult(
    val id: Long,
    val title: String? = null, // dla filmów
    val name: String? = null, // dla seriali
    @SerializedName("media_type") val mediaType: String? = null, // "movie" lub "tv"
    val overview: String? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
    @SerializedName("backdrop_path") val backdropPath: String? = null,
    @SerializedName("release_date") val releaseDate: String? = null, // film
    @SerializedName("first_air_date") val firstAirDate: String? = null, // serial
    @SerializedName("vote_average") val voteAverage: Double? = null,
    @SerializedName("genre_ids") val genreIds: List<Int>? = null
) {
    val displayTitle: String get() = title ?: name ?: "Bez tytułu"
    val effectiveMediaType: String get() = mediaType ?: if (title != null) "movie" else "tv"
    val effectiveDate: String get() = releaseDate ?: firstAirDate ?: ""
}

// Podsumowanie kolekcji (serii filmów, np. Shrek, Harry Potter, Władca Pierścieni)
data class TmdbCollectionSummary(
    val id: Long,
    val name: String,
    @SerializedName("poster_path") val posterPath: String? = null,
    @SerializedName("backdrop_path") val backdropPath: String? = null
)

// Pełna lista części w kolekcji filmowej (/collection/{collection_id})
data class TmdbCollectionDetails(
    val id: Long,
    val name: String,
    val overview: String? = null,
    @SerializedName("poster_path") val posterPath: String? = null,
    val parts: List<TmdbSearchResult> = emptyList()
)

// Szczegóły filmu
data class TmdbMovieDetails(
    val id: Long,
    val title: String,
    val overview: String?,
    val runtime: Int?, // w minutach
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    val genres: List<TmdbGenre>?,
    @SerializedName("production_companies") val productionCompanies: List<TmdbCompany>? = null,
    @SerializedName("belongs_to_collection") val belongsToCollection: TmdbCollectionSummary? = null,
    @SerializedName("vote_average") val voteAverage: Double?
)

// Szczegóły serialu
data class TmdbTvDetails(
    val id: Long,
    val name: String,
    val overview: String?,
    @SerializedName("episode_run_time") val episodeRunTime: List<Int>?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("number_of_seasons") val numberOfSeasons: Int?,
    @SerializedName("number_of_episodes") val numberOfEpisodes: Int?,
    val seasons: List<TmdbSeasonSummary>?,
    @SerializedName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisodeSummary?,
    val genres: List<TmdbGenre>?,
    @SerializedName("created_by") val createdBy: List<TmdbCreator>? = null,
    val networks: List<TmdbNetwork>? = null,
    @SerializedName("production_companies") val productionCompanies: List<TmdbCompany>? = null,
    @SerializedName("origin_country") val originCountry: List<String>? = null,
    @SerializedName("vote_average") val voteAverage: Double?
)

data class TmdbNetwork(
    val id: Long,
    val name: String,
    @SerializedName("origin_country") val originCountry: String? = null
)

data class TmdbCreator(
    val id: Long,
    val name: String,
    @SerializedName("profile_path") val profilePath: String? = null
)

data class TmdbSeasonSummary(
    val id: Long,
    val name: String,
    @SerializedName("season_number") val seasonNumber: Int,
    @SerializedName("episode_count") val episodeCount: Int,
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("poster_path") val posterPath: String?
)

// Szczegóły konkretnego sezonu z listą odcinków
data class TmdbSeasonDetails(
    val id: Long,
    @SerializedName("season_number") val seasonNumber: Int,
    val name: String,
    val overview: String?,
    val episodes: List<TmdbEpisodeSummary>
)

data class TmdbEpisodeSummary(
    val id: Long,
    val name: String,
    @SerializedName("episode_number") val episodeNumber: Int,
    @SerializedName("season_number") val seasonNumber: Int,
    val runtime: Int?, // w minutach
    @SerializedName("air_date") val airDate: String?,
    val overview: String?,
    @SerializedName("still_path") val stillPath: String?,
    @SerializedName("vote_average") val voteAverage: Double?
)

data class TmdbGenre(
    val id: Int,
    val name: String
)

data class TmdbGenresResponse(
    val genres: List<TmdbGenre> = emptyList()
)

data class TmdbCompanySearchResponse(
    val page: Int = 1,
    val results: List<TmdbCompany> = emptyList()
)

data class TmdbCompany(
    val id: Long,
    val name: String,
    @SerializedName("logo_path") val logoPath: String? = null,
    @SerializedName("origin_country") val originCountry: String? = null
)

// Opinie / Komentarze z TMDB
data class TmdbReviewsResponse(
    val id: Long,
    val page: Int,
    val results: List<TmdbReviewItem>,
    @SerializedName("total_results") val totalResults: Int
)

data class TmdbReviewItem(
    val id: String,
    val author: String,
    val content: String,
    @SerializedName("created_at") val createdAt: String?,
    val url: String?,
    @SerializedName("author_details") val authorDetails: TmdbAuthorDetails?
)

data class TmdbAuthorDetails(
    val name: String?,
    val username: String?,
    @SerializedName("avatar_path") val avatarPath: String?,
    val rating: Double?
)

// Nadchodzące seriale / odcinki
data class TmdbTvOnTheAirResponse(
    val page: Int,
    val results: List<TmdbSearchResult>,
    @SerializedName("total_results") val totalResults: Int
)

// Szczegóły odcinka z obsadą i ekipą (credits)
data class TmdbEpisodeDetails(
    val id: Long,
    val name: String?,
    val overview: String?,
    @SerializedName("episode_number") val episodeNumber: Int,
    @SerializedName("season_number") val seasonNumber: Int,
    val runtime: Int?,
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("still_path") val stillPath: String?,
    @SerializedName("vote_average") val voteAverage: Double?,
    @SerializedName("vote_count") val voteCount: Int?,
    val credits: TmdbEpisodeCredits? = null
)

data class TmdbEpisodeCredits(
    val cast: List<TmdbCastMember>? = emptyList(),
    @SerializedName("guest_stars") val guestStars: List<TmdbCastMember>? = emptyList(),
    val crew: List<TmdbCrewMember>? = emptyList()
)

data class TmdbTvCreditsResponse(
    val id: Long,
    val cast: List<TmdbCastMember>? = emptyList(),
    val crew: List<TmdbCrewMember>? = emptyList()
)

data class TmdbCastMember(
    val id: Long,
    val name: String,
    val character: String? = null,
    @SerializedName("profile_path") val profilePath: String? = null,
    val order: Int? = null
)

data class TmdbCrewMember(
    val id: Long,
    val name: String,
    val job: String? = null,
    val department: String? = null,
    @SerializedName("profile_path") val profilePath: String? = null
)

// Gdzie obejrzeć (Watch Providers – JustWatch / TMDB)
data class TmdbWatchProvidersResponse(
    val id: Long,
    val results: Map<String, TmdbCountryWatchProviders> = emptyMap()
)

data class TmdbCountryWatchProviders(
    val link: String? = null,
    val flatrate: List<TmdbWatchProvider>? = null,
    val free: List<TmdbWatchProvider>? = null,
    val ads: List<TmdbWatchProvider>? = null,
    val rent: List<TmdbWatchProvider>? = null,
    val buy: List<TmdbWatchProvider>? = null
)

data class TmdbWatchProvider(
    @SerializedName("provider_id") val providerId: Int,
    @SerializedName("provider_name") val providerName: String,
    @SerializedName("logo_path") val logoPath: String? = null,
    @SerializedName("display_priority") val displayPriority: Int = 999
)

// Połączona filmografia aktora / twórcy (do rekomendacji na bazie aktorów i wykonawców)
data class TmdbPersonCombinedCreditsResponse(
    val id: Long,
    val cast: List<TmdbSearchResult> = emptyList(),
    val crew: List<TmdbSearchResult> = emptyList()
)
