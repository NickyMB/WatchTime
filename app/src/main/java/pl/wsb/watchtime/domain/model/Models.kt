package pl.wsb.watchtime.domain.model

import pl.wsb.watchtime.data.local.entity.MediaEntity

data class WatchStats(
    val totalMinutes: Int = 0,
    val movieMinutes: Int = 0,
    val tvMinutes: Int = 0,
    val watchedMoviesCount: Int = 0,
    val watchedEpisodesCount: Int = 0
) {
    val formattedTotal: String get() = formatMinutes(totalMinutes)
    val formattedMovies: String get() = formatMinutes(movieMinutes)
    val formattedTv: String get() = formatMinutes(tvMinutes)

    val totalDaysFloat: Float
        get() = totalMinutes / (24f * 60f)

    companion object {
        fun formatMinutes(totalMin: Int): String {
            if (totalMin <= 0) return "0 min"
            val days = totalMin / (24 * 60)
            val remainingAfterDays = totalMin % (24 * 60)
            val hours = remainingAfterDays / 60
            val minutes = remainingAfterDays % 60

            val parts = mutableListOf<String>()
            if (days > 0) {
                parts.add("$days dni")
            }
            if (hours > 0) {
                parts.add("$hours godz.")
            }
            if (minutes > 0 || parts.isEmpty()) {
                parts.add("$minutes min")
            }
            return parts.joinToString(" ")
        }
    }
}

data class MediaProgressItem(
    val media: MediaEntity,
    val watchedEpisodesCount: Int,
    val totalEpisodesCount: Int,
    val lastWatchedText: String?,
    val nextEpisodeText: String?,
    val progressFraction: Float,
    val lastWatchedAt: Long = 0L
)

data class UpcomingGroup(
    val dateLabel: String,
    val badgeLabel: String,
    val episodes: List<UpcomingEpisodeCardItem>,
    val dateIso: String = "" // yyyy-MM-dd
)

data class UpcomingEpisodeCardItem(
    val mediaId: Long,
    val showTitle: String,
    val episodeCodeAndTitle: String,
    val timeBadge: String = "03:00",
    val stillPath: String? = null,
    val posterPath: String? = null,
    val airDateIso: String = ""
)

data class MonthlyWatchBar(
    val monthLabel: String,
    val minutes: Int,
    val displayValue: String,
    val normalizedHeight: Float // 0.0 do 1.0
)

data class RecentActivityItem(
    val title: String,
    val dateFormatted: String,
    val durationFormatted: String
)

data class UpcomingEpisodeItem(
    val mediaId: Long,
    val showTitle: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val airDate: String,
    val posterPath: String?,
    val daysUntilAir: Long? = null
)

data class CombinedComment(
    val id: String,
    val localId: Long? = null,
    val remoteId: Long? = null,
    val mediaId: Long,
    val author: String,
    val content: String,
    val rating: Int?, // 1-10
    val dateString: String,
    val isFromTmdb: Boolean,
    val isLocalUser: Boolean,
    val isPublic: Boolean = true,
    val likesCount: Int = 0
)

data class EpisodePersonItem(
    val name: String,
    val role: String,
    val profilePath: String?,
    val isGuest: Boolean = false
)

data class EpisodeDetailsUiState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val mediaId: Long = 0L,
    val showTitle: String = "",
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String = "",
    val overview: String = "",
    val airDate: String = "",
    val runtimeMinutes: Int = 0,
    val voteAverage: Double = 0.0,
    val stillPath: String? = null,
    val cast: List<EpisodePersonItem> = emptyList(),
    val directors: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val musicAndSound: List<Pair<String, String>> = emptyList(), // name to job
    val comments: List<CombinedComment> = emptyList()
)
