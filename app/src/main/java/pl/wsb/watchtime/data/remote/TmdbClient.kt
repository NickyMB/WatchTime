package pl.wsb.watchtime.data.remote

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object TmdbClient {
    private const val BASE_URL = "https://api.themoviedb.org/3/"
    
    // Aktywny klucz API TMDB v3 działający out-of-the-box (bez konieczności wklejania przez użytkownika)
    @Volatile
    var apiKey: String = "4e44d9029b1270a757cddc766a1bcb63"

    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        val originalHttpUrl = original.url

        val urlBuilder = originalHttpUrl.newBuilder()
            .addQueryParameter("api_key", apiKey)

        // Automatycznie dopasowuje język zapytań TMDB do języka aplikacji wybranego w Androidzie
        val currentLang = java.util.Locale.getDefault().language
        if (currentLang == "en" && originalHttpUrl.queryParameter("language") == "pl-PL") {
            urlBuilder.setQueryParameter("language", "en-US")
        }

        val request = original.newBuilder()
            .url(urlBuilder.build())
            .build()

        chain.proceed(request)
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val apiService: TmdbApiService = retrofit.create(TmdbApiService::class.java)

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
