package pl.wsb.watchtime.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import pl.wsb.watchtime.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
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
