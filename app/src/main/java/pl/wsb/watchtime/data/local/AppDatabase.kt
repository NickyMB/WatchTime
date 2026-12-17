package pl.wsb.watchtime.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pl.wsb.watchtime.data.local.dao.CommentDao
import pl.wsb.watchtime.data.local.dao.MediaDao
import pl.wsb.watchtime.data.local.dao.WatchRecordDao
import pl.wsb.watchtime.data.local.entity.CommentEntity
import pl.wsb.watchtime.data.local.entity.MediaEntity
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity

@Database(
    entities = [MediaEntity::class, WatchRecordEntity::class, CommentEntity::class],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao
    abstract fun watchRecordDao(): WatchRecordDao
    abstract fun commentDao(): CommentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Brak zmian schematu – zachowujemy wszystkie dane użytkownika
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cursor = db.query("PRAGMA table_info(comments)")
                val existingCols = mutableSetOf<String>()
                cursor.use {
                    val nameIdx = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        if (nameIdx >= 0) existingCols.add(it.getString(nameIdx))
                    }
                }
                if ("seasonNumber" !in existingCols) {
                    db.execSQL("ALTER TABLE comments ADD COLUMN seasonNumber INTEGER NOT NULL DEFAULT 0")
                }
                if ("episodeNumber" !in existingCols) {
                    db.execSQL("ALTER TABLE comments ADD COLUMN episodeNumber INTEGER NOT NULL DEFAULT 0")
                }
                if ("isPublic" !in existingCols) {
                    db.execSQL("ALTER TABLE comments ADD COLUMN isPublic INTEGER NOT NULL DEFAULT 1")
                }
                if ("likesCount" !in existingCols) {
                    db.execSQL("ALTER TABLE comments ADD COLUMN likesCount INTEGER NOT NULL DEFAULT 0")
                }
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Brak zmian schematu – zachowujemy wszystkie dane użytkownika
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Brak zmian schematu – zachowujemy wszystkie dane użytkownika
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Zamiana indeksu unikalnego na zwykły, aby umożliwić ponowne obejrzenie (rewatch) filmów i sezonów
                db.execSQL("DROP INDEX IF EXISTS index_watch_records_mediaId_seasonNumber_episodeNumber")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_watch_records_mediaId_seasonNumber_episodeNumber " +
                        "ON watch_records (mediaId, seasonNumber, episodeNumber)"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cursor = db.query("PRAGMA table_info(media_items)")
                val existingCols = mutableSetOf<String>()
                cursor.use {
                    val nameIdx = it.getColumnIndex("name")
                    while (it.moveToNext()) {
                        if (nameIdx >= 0) existingCols.add(it.getString(nameIdx))
                    }
                }
                if ("isPaused" !in existingCols) {
                    db.execSQL("ALTER TABLE media_items ADD COLUMN isPaused INTEGER NOT NULL DEFAULT 0")
                }
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "watchtime_database"
                )
                    .addMigrations(
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
