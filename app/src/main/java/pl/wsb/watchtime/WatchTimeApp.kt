package pl.wsb.watchtime

import android.app.Application
import pl.wsb.watchtime.data.local.AppDatabase
import pl.wsb.watchtime.data.notifications.NotificationHelper
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.data.sync.GoogleSyncManager

class WatchTimeApp : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var googleSyncManager: GoogleSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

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

    companion object {
        lateinit var instance: WatchTimeApp
            private set
    }
}
