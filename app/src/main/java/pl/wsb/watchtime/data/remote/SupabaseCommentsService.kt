package pl.wsb.watchtime.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import pl.wsb.watchtime.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class SupabaseCommentDto(
    val id: Long? = null,
    @SerializedName("media_id") val mediaId: Long,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
    val author: String,
    val content: String,
    val rating: Int,
    @SerializedName("likes_count") val likesCount: Int = 0,
    @SerializedName("created_at") val createdAt: String? = null
)

data class SupabaseInsertCommentRequest(
    @SerializedName("media_id") val mediaId: Long,
    @SerializedName("season_number") val seasonNumber: Int = 0,
    @SerializedName("episode_number") val episodeNumber: Int = 0,
    val author: String,
    val content: String,
    val rating: Int
)

data class SupabaseLikeRequest(
    @SerializedName("p_comment_id") val commentId: Long
)

data class FriendWatchingItem(
    val id: Long,
    val title: String,
    val mediaType: String,
    val posterPath: String? = null,
    val watchedCount: Int = 0,
    val totalCount: Int = 1
)

data class SupabaseUserProfileDto(
    @SerializedName("friend_code") val friendCode: String,
    val nickname: String,
    @SerializedName("total_minutes") val totalMinutes: Int = 0,
    @SerializedName("watched_movies_count") val watchedMoviesCount: Int = 0,
    @SerializedName("watched_episodes_count") val watchedEpisodesCount: Int = 0,
    @SerializedName("watching_json") val watchingJson: String = "[]",
    @SerializedName("photo_url") val photoUrl: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

data class SupabaseFriendshipDto(
    @SerializedName("user_code") val userCode: String,
    @SerializedName("friend_code") val friendCode: String
)

data class SupabaseCloudBackupDto(
    @SerializedName("account_hash") val accountHash: String,
    @SerializedName("payload_json") val payloadJson: String,
    @SerializedName("updated_at") val updatedAt: String? = null
)

interface SupabaseCommentsApi {

    @GET("rest/v1/comments")
    suspend fun getComments(
        @Query("media_id") mediaIdFilter: String,
        @Query("season_number") seasonFilter: String,
        @Query("episode_number") episodeFilter: String,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 50
    ): List<SupabaseCommentDto>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/comments")
    suspend fun insertComment(
        @Body request: SupabaseInsertCommentRequest
    ): List<SupabaseCommentDto>

    @POST("rest/v1/rpc/increment_comment_like")
    suspend fun incrementLike(
        @Body request: SupabaseLikeRequest
    )

    @Headers("Prefer: resolution=merge-duplicates,return=representation")
    @POST("rest/v1/user_profiles")
    suspend fun upsertUserProfile(
        @Body profile: SupabaseUserProfileDto
    ): List<SupabaseUserProfileDto>

    @GET("rest/v1/user_profiles")
    suspend fun getProfileByCode(
        @Query("friend_code") friendCodeFilter: String
    ): List<SupabaseUserProfileDto>

    @GET("rest/v1/user_profiles")
    suspend fun getProfilesByCodes(
        @Query("friend_code") friendCodesInFilter: String
    ): List<SupabaseUserProfileDto>

    @GET("rest/v1/user_profiles")
    suspend fun searchProfiles(
        @Query("or") orFilter: String,
        @Query("limit") limit: Int = 15
    ): List<SupabaseUserProfileDto>

    @GET("rest/v1/user_profiles")
    suspend fun getAllProfiles(
        @Query("order") order: String = "total_minutes.desc",
        @Query("limit") limit: Int = 100
    ): List<SupabaseUserProfileDto>

    @Headers("Prefer: resolution=ignore-duplicates")
    @POST("rest/v1/friendships")
    suspend fun addFriendship(
        @Body friendship: SupabaseFriendshipDto
    )

    @GET("rest/v1/friendships")
    suspend fun getFriendships(
        @Query("user_code") userCodeFilter: String
    ): List<SupabaseFriendshipDto>

    @DELETE("rest/v1/friendships")
    suspend fun deleteFriendship(
        @Query("user_code") userCodeFilter: String,
        @Query("friend_code") friendCodeFilter: String
    )

    @Headers("Prefer: resolution=merge-duplicates,return=representation")
    @POST("rest/v1/user_cloud_backups")
    suspend fun upsertCloudBackup(
        @Body backup: SupabaseCloudBackupDto
    ): List<SupabaseCloudBackupDto>

    @GET("rest/v1/user_cloud_backups")
    suspend fun getCloudBackup(
        @Query("account_hash") accountHashFilter: String
    ): List<SupabaseCloudBackupDto>
}

object SupabaseClient {

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val apiService: SupabaseCommentsApi? by lazy {
        if (!isConfigured) return@lazy null

        val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/') + "/"
        val anonKey = BuildConfig.SUPABASE_ANON_KEY.trim()

        val authInterceptor = Interceptor { chain ->
            val builder = chain.request().newBuilder()
                .addHeader("apikey", anonKey)
                .addHeader("Content-Type", "application/json")
            if (anonKey.startsWith("eyJ")) {
                builder.addHeader("Authorization", "Bearer $anonKey")
            }
            chain.proceed(builder.build())
        }

        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttp = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SupabaseCommentsApi::class.java)
    }
}
