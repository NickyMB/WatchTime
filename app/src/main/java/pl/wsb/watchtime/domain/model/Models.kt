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
        const val MINUTES_PER_HOUR = 60
        const val MINUTES_PER_DAY = 24 * 60
        const val MINUTES_PER_MONTH = 30 * MINUTES_PER_DAY
        const val MINUTES_PER_YEAR = 365 * MINUTES_PER_DAY

        fun formatMinutes(totalMin: Int): String {
            if (totalMin <= 0) return "0 min"
            val years = totalMin / MINUTES_PER_YEAR
            val afterYears = totalMin % MINUTES_PER_YEAR
            val months = afterYears / MINUTES_PER_MONTH
            val afterMonths = afterYears % MINUTES_PER_MONTH
            val days = afterMonths / MINUTES_PER_DAY
            val afterDays = afterMonths % MINUTES_PER_DAY
            val hours = afterDays / MINUTES_PER_HOUR
            val minutes = afterDays % MINUTES_PER_HOUR

            val parts = mutableListOf<String>()
            if (years > 0) {
                val yLabel = when {
                    years == 1 -> "rok"
                    years % 10 in 2..4 && years % 100 !in 12..14 -> "lata"
                    else -> "lat"
                }
                parts.add("$years $yLabel")
            }
            if (months > 0) {
                parts.add("$months mies.")
            }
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

        /**
         * Zlokalizowany format czasu oglądania (PL: "3 dni 14 godz. 20 min", EN: "3d 14h 20m").
         */
        fun formatMinutesLocalized(
            totalMin: Int,
            isPolish: Boolean = java.util.Locale.getDefault().language == "pl"
        ): String {
            if (isPolish) return formatMinutes(totalMin)
            if (totalMin <= 0) return "0 min"
            val years = totalMin / MINUTES_PER_YEAR
            val afterYears = totalMin % MINUTES_PER_YEAR
            val months = afterYears / MINUTES_PER_MONTH
            val afterMonths = afterYears % MINUTES_PER_MONTH
            val days = afterMonths / MINUTES_PER_DAY
            val afterDays = afterMonths % MINUTES_PER_DAY
            val hours = afterDays / MINUTES_PER_HOUR
            val minutes = afterDays % MINUTES_PER_HOUR

            val parts = mutableListOf<String>()
            if (years > 0) parts.add("${years}y")
            if (months > 0) parts.add("${months}mo")
            if (days > 0) parts.add("${days}d")
            if (hours > 0) parts.add("${hours}h")
            if (minutes > 0 || parts.isEmpty()) parts.add("${minutes}m")
            return parts.joinToString(" ")
        }

        /**
         * Kompaktowy format pozostałego czasu do końca serialu/filmu (np. "58 min", "5 h 1 min", "1 d. 10 h").
         */
        fun formatCompactRemaining(totalMin: Int, isPolish: Boolean): String {
            if (totalMin <= 0) return "0 min"
            val days = totalMin / MINUTES_PER_DAY
            val afterDays = totalMin % MINUTES_PER_DAY
            val hours = afterDays / MINUTES_PER_HOUR
            val minutes = afterDays % MINUTES_PER_HOUR

            return when {
                days > 0 -> {
                    val dUnit = if (isPolish) "d." else "d"
                    val hUnit = "h"
                    if (hours > 0) "$days $dUnit $hours $hUnit" else "$days $dUnit"
                }
                hours > 0 -> {
                    if (minutes > 0) "$hours h $minutes min" else "$hours h"
                }
                else -> "$minutes min"
            }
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
    val lastWatchedAt: Long = 0L,
    val remainingEpisodesCount: Int = 0,
    val remainingMinutes: Int = 0,
    val singleEpisodeMinutes: Int = 0,
    val nextSeasonNumber: Int = 1,
    val nextEpisodeNumber: Int = 1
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
    val timeBadge: String = "",
    val airTimeHint: String = "",
    val stillPath: String? = null,
    val posterPath: String? = null,
    val airDateIso: String = "",
    val mediaType: String = "tv"
)

data class MonthlyWatchBar(
    val monthLabel: String,
    val minutes: Int,
    val episodesCount: Int = 0,
    val moviesCount: Int = 0,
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

data class FriendProfileItem(
    val friendCode: String,
    val nickname: String,
    val totalMinutes: Int,
    val watchedMoviesCount: Int,
    val watchedEpisodesCount: Int,
    val watchingItems: List<pl.wsb.watchtime.data.remote.FriendWatchingItem> = emptyList(),
    val photoUrl: String? = null
)
