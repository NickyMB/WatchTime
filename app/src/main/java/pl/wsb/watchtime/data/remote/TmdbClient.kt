package pl.wsb.watchtime.data.remote

import android.content.Context
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import pl.wsb.watchtime.BuildConfig
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

object TmdbClient {
    private const val BASE_URL = "https://api.themoviedb.org/3/"
    private const val HTTP_CACHE_SIZE_BYTES = 25L * 1024L * 1024L // 25 MB

    // Aktywny klucz API TMDB v3 działający out-of-the-box (bez konieczności wklejania przez użytkownika)
    @Volatile
    var apiKey: String = "4e44d9029b1270a757cddc766a1bcb63"

    @Volatile
    private var cacheDir: File? = null

    fun init(context: Context) {
        cacheDir = File(context.applicationContext.cacheDir, "tmdb_http_cache")
    }

    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        val originalHttpUrl = original.url

        val urlBuilder = originalHttpUrl.newBuilder()
            .addQueryParameter("api_key", apiKey)

        // Automatycznie dopasowuje język zapytań TMDB do języka aplikacji wybranego w Androidzie
        val tmdbLang = when (java.util.Locale.getDefault().language) {
            "pl" -> "pl-PL"
            "de" -> "de-DE"
            "es" -> "es-ES"
            "it" -> "it-IT"
            "fr" -> "fr-FR"
            else -> "en-US"
        }
        if (originalHttpUrl.queryParameter("language") == "pl-PL" && tmdbLang != "pl-PL") {
            urlBuilder.setQueryParameter("language", tmdbLang)
        }

        val request = original.newBuilder()
            .url(urlBuilder.build())
            .build()

        chain.proceed(request)
    }

    // Cache'uje odpowiedzi GET z TMDB na 10 minut, dzięki czemu powrót na kartę serialu, sezonów czy szukania jest natychmiastowy
    private val cacheControlNetworkInterceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (request.method.equals("GET", ignoreCase = true) && response.isSuccessful) {
            val cacheControl = CacheControl.Builder()
                .maxAge(10, TimeUnit.MINUTES)
                .build()
            response.newBuilder()
                .removeHeader("Pragma")
                .header("Cache-Control", cacheControl.toString())
                .build()
        } else {
            response
        }
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
    }

    private val okHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor(authInterceptor)
            .addNetworkInterceptor(cacheControlNetworkInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)

        cacheDir?.let { dir ->
            builder.cache(Cache(dir, HTTP_CACHE_SIZE_BYTES))
        }

        builder.build()
    }

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val apiService: TmdbApiService by lazy {
        retrofit.create(TmdbApiService::class.java)
    }

    /**
     * Zwraca pełny URL do plakatu lub tła TMDB
     * @param path np. "/1XS1oqL89opfnbLl8WnZY1O1uJx.jpg"
     * @param size rozmiar np. "w500", "w780", "original"
     */
    fun getImageUrl(path: String?, size: String = "w500"): String? {
        return if (!path.isNullOrEmpty()) {
            "https://image.tmdb.org/t/p/$size$path"
        } else {
            null
        }
    }
}
