package pl.wsb.watchtime.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.data.remote.model.TmdbSearchResult
import pl.wsb.watchtime.domain.model.MediaProgressItem
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.DarkCard
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: WatchTimeViewModel,
    listState: LazyListState = rememberLazyListState(),
    onNavigateToMedia: (Long, String) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Moje Seriale, 1 = Moje Filmy
    var selectedFilter by rememberSaveable { mutableIntStateOf(2) } // Domyślnie: 2 = W trakcie (dalej oglądane seriale)
    var isGridView by rememberSaveable { mutableStateOf(false) }
    var recToExcludeDialog by remember { mutableStateOf<TmdbSearchResult?>(null) }

    val mediaItems by viewModel.mediaProgressList.collectAsState()
    val recommendations by viewModel.recommendations.collectAsState()
    val excludedRecIds by viewModel.excludedRecommendationIds.collectAsState()
    val calendarGroups by viewModel.calendarGroups.collectAsState()

    val todayIso = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }
    val upcomingMediaIds = remember(calendarGroups) {
        calendarGroups.flatMap { it.episodes }.map { it.mediaId }.toSet()
    }

    val filteredItems = remember(mediaItems, selectedTab, selectedFilter, upcomingMediaIds, todayIso) {
        val typeFiltered = mediaItems.filter {
            if (selectedTab == 0) it.media.mediaType == "tv" else it.media.mediaType == "movie"
        }
        fun isUnreleased(item: MediaProgressItem): Boolean {
            val d = item.media.releaseDate.trim()
            return d.length >= 10 && d.take(10) > todayIso
        }
        when (selectedFilter) {
            1 -> typeFiltered.filter { !it.media.isPaused && it.progressFraction >= 1.0f }
            2 -> if (selectedTab == 0) {
                typeFiltered.filter { !it.media.isPaused && !isUnreleased(it) && it.progressFraction in 0.001f..0.999f }
            } else {
                typeFiltered.filter { !it.media.isPaused && !isUnreleased(it) && it.progressFraction < 1.0f }
            }
            3 -> typeFiltered.filter { it.media.isPaused }
            4 -> typeFiltered.filter { !it.media.isPaused && (isUnreleased(it) || it.media.id in upcomingMediaIds) }
            else -> typeFiltered.filter { !it.media.isPaused }
        }
    }

    val tabRecommendations = remember(recommendations, mediaItems, selectedTab, excludedRecIds) {
        val libraryIds = mediaItems.map { it.media.id }.toSet()
        val targetType = if (selectedTab == 0) "tv" else "movie"
        recommendations.filter {
            it.effectiveMediaType == targetType && it.id !in libraryIds && it.id !in excludedRecIds
        }
    }

    // Okno po przytrzymaniu karty na liście „Mogą Ci się spodobać”
    recToExcludeDialog?.let { rec ->
        AlertDialog(
            onDismissRequest = { recToExcludeDialog = null },
            containerColor = DarkCard,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD5D2DF),
            title = {
                Text(
                    text = rec.displayTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.rec_exclude_dialog_text),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.excludeRecommendationItem(rec)
                        recToExcludeDialog = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6B81))
                ) {
                    Text(stringResource(R.string.rec_exclude_confirm), color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { recToExcludeDialog = null }) {
                    Text(stringResource(R.string.common_cancel), color = Color(0xFFB5B2C2))
                }
            }
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Górny pasek zakładek (Moje Seriale / Moje Filmy / Ikona widoku siatki)
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tab: Moje Seriale
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedTab = 0 },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.tab_my_series),
                            color = if (selectedTab == 0) PurpleAccent else Color(0xFFB59CE8).copy(alpha = 0.7f),
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(
                                    if (selectedTab == 0) PurpleAccent else Color.Transparent,
                                    RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                                )
                        )
                    }

                    // Tab: Moje Filmy
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedTab = 1 },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.tab_my_movies),
                            color = if (selectedTab == 1) PurpleAccent else Color(0xFFB59CE8).copy(alpha = 0.7f),
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(
                                    if (selectedTab == 1) PurpleAccent else Color.Transparent,
                                    RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                                )
                        )
                    }

                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = "Zmień widok",
                            tint = PurpleAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFF282534), thickness = 1.dp)
            }
        }

        // Pigułki filtrów (W trakcie, Wszystkie, Zakończone, Wstrzymane)
        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    FilterChipCustom(
                        label = stringResource(R.string.filter_in_progress),
                        isSelected = selectedFilter == 2,
                        onClick = { selectedFilter = 2 }
                    )
                }
                item {
                    FilterChipCustom(
                        label = stringResource(R.string.filter_all),
                        isSelected = selectedFilter == 0,
                        onClick = { selectedFilter = 0 }
                    )
                }
                item {
                    FilterChipCustom(
                        label = stringResource(R.string.filter_completed),
                        isSelected = selectedFilter == 1,
                        onClick = { selectedFilter = 1 }
                    )
                }
                item {
                    FilterChipCustom(
                        label = stringResource(R.string.filter_upcoming),
                        isSelected = selectedFilter == 4,
                        onClick = { selectedFilter = 4 }
                    )
                }
                if (selectedTab == 0) {
                    item {
                        FilterChipCustom(
                            label = stringResource(R.string.filter_paused),
                            isSelected = selectedFilter == 3,
                            onClick = { selectedFilter = 3 }
                        )
                    }
                }
            }
        }

        // Lista kart lub siatka plakatów
        if (filteredItems.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedTab == 0) {
                            "Brak seriali w tej kategorii. Użyj wyszukiwarki, aby dodać!"
                        } else {
                            "Brak filmów w tej kategorii. Użyj wyszukiwarki, aby dodać!"
                        },
                        color = Color(0xFF8E8A9C),
                        fontSize = 15.sp
                    )
                }
            }
        } else if (isGridView) {
            val rows = filteredItems.chunked(3)
            items(rows, key = { row -> row.joinToString("_") { "${it.media.id}_${it.media.mediaType}" } }) { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { item ->
                        MediaGridCard(
                            item = item,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateToMedia(item.media.id, item.media.mediaType) }
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(filteredItems, key = { it.media.id }) { item ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MediaProgressCard(
                        item = item,
                        onClick = { onNavigateToMedia(item.media.id, item.media.mediaType) },
                        onQuickMarkWatched = if (item.remainingEpisodesCount > 0 && item.progressFraction < 1.0f) {
                            {
                                if (item.media.mediaType == "movie") {
                                    viewModel.quickMarkMovieWatchedFromHome(item.media)
                                } else {
                                    viewModel.quickMarkNextEpisodeWatchedFromHome(item)
                                }
                            }
                        } else null
                    )
                }
            }
        }

        // Sekcja "Mogą Ci się spodobać (Seriale / Filmy)"
        if (tabRecommendations.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = if (selectedTab == 0) stringResource(R.string.rec_series_title) else stringResource(R.string.rec_movies_title),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Text(
                        text = stringResource(R.string.rec_long_press_hint),
                        color = Color(0xFF9C98A8),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        items(tabRecommendations, key = { it.id }) { rec ->
                            val posterUrl = TmdbClient.getImageUrl(rec.posterPath, "w342")
                            Card(
                                modifier = Modifier
                                    .width(122.dp)
                                    .height(178.dp)
                                    .combinedClickable(
                                        onClick = { onNavigateToMedia(rec.id, rec.effectiveMediaType) },
                                        onLongClick = { recToExcludeDialog = rec }
                                    ),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                            ) {
                                AsyncImage(
                                    model = posterUrl,
                                    contentDescription = rec.displayTitle,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilterChipCustom(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (isSelected) Color(0xFF3E3850) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (isSelected) Color(0xFF3E3850) else Color(0xFF4C485B),
                shape = shape
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.White else Color(0xFFD5D2DF),
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
fun MediaProgressCard(
    item: MediaProgressItem,
    onClick: () -> Unit,
    onQuickMarkWatched: (() -> Unit)? = null
) {
    val isPolish = remember { java.util.Locale.getDefault().language == "pl" }
    val backdropUrl = TmdbClient.getImageUrl(item.media.backdropPath ?: item.media.posterPath, "w780")
    val posterUrl = TmdbClient.getImageUrl(item.media.posterPath, "w342")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1D1B26))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Subtelne tło (backdrop) przenikające po prawej stronie karty
            if (backdropUrl != null) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.28f,
                    modifier = Modifier.matchParentSize()
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF51A1822),
                                Color(0xDC1A1822),
                                Color(0xB81A1822)
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Plakat po lewej
                AsyncImage(
                    model = posterUrl,
                    contentDescription = item.media.title,
                    modifier = Modifier
                        .size(width = 76.dp, height = 114.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2C2938)),
                    contentScale = ContentScale.Crop
                )

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 114.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = item.media.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(3.dp))

                        val subtitle = if (item.media.mediaType == "tv") {
                            if (item.remainingEpisodesCount > 0) {
                                "S${item.nextSeasonNumber} • E${item.nextEpisodeNumber}  (${item.watchedEpisodesCount}/${item.totalEpisodesCount} ${stringResource(R.string.home_ep_short)})"
                            } else {
                                item.lastWatchedText ?: "${item.watchedEpisodesCount}/${item.totalEpisodesCount} ${stringResource(R.string.home_ep_short)}"
                            }
                        } else {
                            item.lastWatchedText ?: item.nextEpisodeText
                        }

                        if (!subtitle.isNullOrEmpty()) {
                            Text(
                                text = subtitle,
                                color = Color(0xFFBDB9CC),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (item.progressFraction > 0f) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0x33FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction = item.progressFraction.coerceIn(0.03f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(PurpleAccent)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Dolny pasek-pigułka: po lewej długość odcinka/filmu, po prawej ile zostało do końca + szybki przycisk ✓
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val runtimeLabel = "${item.singleEpisodeMinutes} min"
                        val remainingLabel = if (item.remainingMinutes > 0) {
                            val timeLeft = pl.wsb.watchtime.domain.model.WatchStats.formatCompactRemaining(
                                item.remainingMinutes,
                                isPolish
                            )
                            if (item.media.mediaType == "tv") {
                                "${item.remainingEpisodesCount} ${stringResource(R.string.home_ep_short)} • $timeLeft"
                            } else {
                                "$timeLeft ${stringResource(R.string.home_left_suffix)}"
                            }
                        } else {
                            stringResource(R.string.home_completed_badge)
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xCC111018))
                                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(50))
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = runtimeLabel,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = remainingLabel,
                                color = if (item.remainingMinutes > 0) Color(0xFFE5E1F2) else Color(0xFF81C784),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (onQuickMarkWatched != null) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0x33BB86FC))
                                    .border(1.dp, PurpleAccent.copy(alpha = 0.65f), RoundedCornerShape(50))
                                    .clickable { onQuickMarkWatched() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.home_mark_next_watched),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaGridCard(
    item: MediaProgressItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .aspectRatio(0.67f)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = TmdbClient.getImageUrl(item.media.posterPath, "w342"),
                contentDescription = item.media.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (item.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction.coerceIn(0.05f, 1f))
                            .fillMaxHeight()
                            .background(PurpleAccent)
                    )
                }
            }
        }
    }
}
