package pl.wsb.watchtime.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "media_items")
data class MediaEntity(
    @PrimaryKey
    val id: Long, // TMDB ID
    val title: String,
    val mediaType: String, // "movie" lub "tv"
    val posterPath: String?,
    val backdropPath: String?,
    val overview: String,
    val releaseDate: String,
    val runtimeMinutes: Int, // Długość filmu lub średnia długość odcinka
    val numberOfSeasons: Int = 1,
    val numberOfEpisodes: Int = 1,
    val genres: String = "",
    val voteAverage: Double = 0.0,
    val inLibrary: Boolean = true,
    val isFavorite: Boolean = false,
    val isPaused: Boolean = false
)
