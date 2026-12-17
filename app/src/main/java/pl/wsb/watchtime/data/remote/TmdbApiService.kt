package pl.wsb.watchtime.data.remote

import pl.wsb.watchtime.data.remote.model.*
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface TmdbApiService {

    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbMovieDetails

    @GET("collection/{collection_id}")
    suspend fun getMovieCollection(
        @Path("collection_id") collectionId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbCollectionDetails

    @GET("tv/{tv_id}")
    suspend fun getTvDetails(
        @Path("tv_id") tvId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbTvDetails

    @GET("tv/{tv_id}/season/{season_number}")
    suspend fun getTvSeasonDetails(
        @Path("tv_id") tvId: Long,
        @Path("season_number") seasonNumber: Int,
        @Query("language") language: String = "pl-PL"
    ): TmdbSeasonDetails

    @GET("movie/{movie_id}/recommendations")
    suspend fun getMovieRecommendations(
        @Path("movie_id") movieId: Long,
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("tv/{tv_id}/recommendations")
    suspend fun getTvRecommendations(
        @Path("tv_id") tvId: Long,
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("trending/all/week")
    suspend fun getTrendingWeekly(
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("movie/{movie_id}/reviews")
    suspend fun getMovieReviews(
        @Path("movie_id") movieId: Long,
        @Query("language") language: String = "en-US", // Większość recenzji na TMDB jest w en-US
        @Query("page") page: Int = 1
    ): TmdbReviewsResponse

    @GET("tv/{tv_id}/reviews")
    suspend fun getTvReviews(
        @Path("tv_id") tvId: Long,
        @Query("language") language: String = "en-US",
        @Query("page") page: Int = 1
    ): TmdbReviewsResponse

    @GET("tv/on_the_air")
    suspend fun getTvOnTheAir(
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbTvOnTheAirResponse

    @GET("tv/{tv_id}/season/{season_number}/episode/{episode_number}")
    suspend fun getEpisodeDetails(
        @Path("tv_id") tvId: Long,
        @Path("season_number") seasonNumber: Int,
        @Path("episode_number") episodeNumber: Int,
        @Query("language") language: String = "pl-PL",
        @Query("append_to_response") appendToResponse: String = "credits"
    ): TmdbEpisodeDetails

    @GET("tv/{tv_id}/credits")
    suspend fun getTvCredits(
        @Path("tv_id") tvId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbTvCreditsResponse

    @GET("movie/{movie_id}/credits")
    suspend fun getMovieCredits(
        @Path("movie_id") movieId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbTvCreditsResponse

    @GET("person/{person_id}/combined_credits")
    suspend fun getPersonCombinedCredits(
        @Path("person_id") personId: Long,
        @Query("language") language: String = "pl-PL"
    ): TmdbPersonCombinedCreditsResponse

    @GET("discover/tv")
    suspend fun discoverTvByGenres(
        @Query("with_genres") genreIds: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("discover/movie")
    suspend fun discoverMoviesByGenres(
        @Query("with_genres") genreIds: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("genre/movie/list")
    suspend fun getMovieGenres(
        @Query("language") language: String = "pl-PL"
    ): TmdbGenresResponse

    @GET("genre/tv/list")
    suspend fun getTvGenres(
        @Query("language") language: String = "pl-PL"
    ): TmdbGenresResponse

    @GET("search/company")
    suspend fun searchCompanies(
        @Query("query") query: String,
        @Query("page") page: Int = 1
    ): TmdbCompanySearchResponse

    @GET("discover/movie")
    suspend fun discoverMoviesByCompany(
        @Query("with_companies") companyId: Long,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("discover/tv")
    suspend fun discoverTvByCompany(
        @Query("with_companies") companyId: Long,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("language") language: String = "pl-PL",
        @Query("page") page: Int = 1
    ): TmdbSearchResponse

    @GET("movie/{movie_id}/watch/providers")
    suspend fun getMovieWatchProviders(
        @Path("movie_id") movieId: Long
    ): TmdbWatchProvidersResponse

    @GET("tv/{tv_id}/watch/providers")
    suspend fun getTvWatchProviders(
        @Path("tv_id") tvId: Long
    ): TmdbWatchProvidersResponse
}
