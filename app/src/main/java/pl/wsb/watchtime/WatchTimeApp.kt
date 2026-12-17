package pl.wsb.watchtime

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import pl.wsb.watchtime.data.local.AppDatabase
import pl.wsb.watchtime.data.notifications.NotificationHelper
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.data.sync.GoogleSyncManager

class WatchTimeApp : Application(), ImageLoaderFactory {

    lateinit var database: AppDatabase
        private set

    lateinit var googleSyncManager: GoogleSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Cache HTTP dla zapytań TMDB (25 MB na dysku)
        TmdbClient.init(this)

        // Rejestracja kategorii (kanałów) powiadomień w ustawieniach systemu Android
        NotificationHelper.createNotificationChannels(this)

        // Inicjalizacja bazy danych Room
        database = AppDatabase.getDatabase(this)

        // Inicjalizacja Menedżera Konta Google & Synchronizacji
        googleSyncManager = GoogleSyncManager(this, database)

        // Wczytanie domyślnego klucza API z BuildConfig jeśli dostępny
        if (BuildConfig.TMDB_API_KEY.isNotBlank() && BuildConfig.TMDB_API_KEY != "YOUR_TMDB_API_KEY_HERE") {
            TmdbClient.apiKey = BuildConfig.TMDB_API_KEY
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(80L * 1024L * 1024L) // 80 MB cache plakatów
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(120)
            .build()
    }

    companion object {
        lateinit var instance: WatchTimeApp
            private set
    }
}
