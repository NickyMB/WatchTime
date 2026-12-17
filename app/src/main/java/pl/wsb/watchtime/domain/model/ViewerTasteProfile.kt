package pl.wsb.watchtime.domain.model

data class PieSliceItem(
    val label: String,
    val count: Int,
    val sharePercent: Float
)

data class YearWatchedMediaItem(
    val id: Long,
    val title: String,
    val mediaType: String,
    val posterPath: String?,
    val watchCount: Int,
    val totalMinutes: Int
)

data class ViewerTasteProfile(
    val genreSlices: List<PieSliceItem> = emptyList(),
    val actorSlices: List<PieSliceItem> = emptyList(),
    val creatorSlices: List<PieSliceItem> = emptyList(),
    val publisherSlices: List<PieSliceItem> = emptyList(),
    val availableYears: List<Int> = emptyList(),
    val selectedYear: Int? = null,
    val watchedTitlesInPeriod: List<YearWatchedMediaItem> = emptyList(),
    val estimatedAge: Int? = null,
    val ageRangeLabel: String = "",
    val ageExplanation: String = "",
    val isLoading: Boolean = false
) {
    val hasAnyData: Boolean
        get() = genreSlices.isNotEmpty() ||
            actorSlices.isNotEmpty() ||
            creatorSlices.isNotEmpty() ||
            publisherSlices.isNotEmpty() ||
            watchedTitlesInPeriod.isNotEmpty()
}
