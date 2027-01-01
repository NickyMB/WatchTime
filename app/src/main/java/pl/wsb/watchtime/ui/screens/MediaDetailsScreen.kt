package pl.wsb.watchtime.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.domain.model.CombinedComment
import pl.wsb.watchtime.domain.model.EpisodeDetailsUiState
import pl.wsb.watchtime.domain.model.EpisodePersonItem
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.DarkCard
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.PurpleDeep
import pl.wsb.watchtime.ui.theme.PurplePrimary
import pl.wsb.watchtime.ui.theme.SuccessGreen
import pl.wsb.watchtime.ui.viewmodel.WatchProviderItem
import pl.wsb.watchtime.ui.viewmodel.WatchProvidersInfo
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaDetailsScreen(
    viewModel: WatchTimeViewModel,
    onBack: () -> Unit,
    onNavigateToMedia: (Long, String) -> Unit = { id, type -> viewModel.selectMedia(id, type) }
) {
    val state by viewModel.selectedMediaState.collectAsState()
    val episodeDetails by viewModel.episodeDetailsState.collectAsState()
    val savedNickname by viewModel.userNickname.collectAsState()
    val excludedRecIds by viewModel.excludedRecommendationIds.collectAsState()
    val libraryMedia by viewModel.libraryMedia.collectAsState()
    val libraryIds = remember(libraryMedia) { libraryMedia.map { it.id }.toSet() }
    val media = state.mediaEntity
    val todayIso = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }

    var newCommentText by rememberSaveable(media?.id) { mutableStateOf("") }
    var userRating by rememberSaveable(media?.id) { mutableFloatStateOf(8f) }
    var nicknameInput by rememberSaveable(savedNickname) { mutableStateOf(savedNickname) }

    if (state.isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = PurpleAccent)
        }
        return
    }

    if (media == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.details_not_found), color = Color.White)
        }
        return
    }

    // Arkusz ze szczegółami odcinka (obsada, goście, muzyka, twórcy, publiczne komentarze)
    if (episodeDetails.isVisible) {
        val isEpWatched = state.watchedEpisodeNumbers.contains(episodeDetails.episodeNumber) &&
            state.selectedSeasonNumber == episodeDetails.seasonNumber

        EpisodeDetailsBottomSheet(
            state = episodeDetails,
            isWatched = isEpWatched,
            savedNickname = savedNickname,
            onDismiss = { viewModel.closeEpisodeDetails() },
            onToggleWatched = { viewModel.toggleEpisodeWatched(episodeDetails.episodeNumber) },
            onAddComment = { text, rating, nick ->
                viewModel.addEpisodeComment(text, rating, nick)
            },
            onLikeComment = { localId, remoteId -> viewModel.likeComment(localId, remoteId) }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground),
        contentPadding = PaddingValues(bottom = 80.dp)
    ) {
        // Plakat i tło
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            ) {
                val backdropUrl = TmdbClient.getImageUrl(media.backdropPath ?: media.posterPath, "w780")
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = media.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Black.copy(alpha = 0.85f)
                                )
                            )
                        )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .padding(16.dp)
                        .align(Alignment.TopStart)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Wstecz",
                        tint = Color.White
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${if (state.isMovie) stringResource(R.string.common_movie) else stringResource(R.string.common_series)} • ${media.genres} • TMDB ★ ${String.format(java.util.Locale.US, "%.1f", media.voteAverage)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PurpleAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val avgText = if (state.userAverageRating != null && state.userRatingsCount > 0) {
                        "Ocena użytkowników: ★ ${String.format(java.util.Locale.US, "%.1f", state.userAverageRating)}/10 (${state.userRatingsCount})"
                    } else {
                        "Ocena użytkowników: brak ocen"
                    }
                    Text(
                        text = avgText,
                        color = Color(0xFFD5D2DF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Opis fabuły + przycisk biblioteki
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                OutlinedButton(
                    onClick = { viewModel.toggleInLibrary() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (media.inLibrary) PurplePrimary.copy(alpha = 0.22f) else Color.Transparent,
                        contentColor = if (media.inLibrary) PurpleAccent else Color.White
                    )
                ) {
                    Icon(
                        if (media.inLibrary) Icons.Default.CheckCircle else Icons.Default.Add,
                        contentDescription = null,
                        tint = PurpleAccent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (media.inLibrary) stringResource(R.string.details_in_library) else stringResource(R.string.details_add_library),
                        fontWeight = FontWeight.Bold
                    )
                }

                // Opcja „Wstrzymano oglądanie” dla seriali – ukrywa serial ze strony głównej
                if (!state.isMovie) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val amberColor = Color(0xFFFFB74D)
                    OutlinedButton(
                        onClick = { viewModel.toggleMediaPaused() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (media.isPaused) amberColor.copy(alpha = 0.16f) else Color.Transparent,
                            contentColor = if (media.isPaused) amberColor else Color(0xFFD5D2DF)
                        )
                    ) {
                        Icon(
                            imageVector = if (media.isPaused) Icons.Default.PlayArrow else Icons.Default.PauseCircleOutline,
                            contentDescription = null,
                            tint = if (media.isPaused) amberColor else Color(0xFFB5B2C2)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (media.isPaused) {
                                stringResource(R.string.details_paused_resume)
                            } else {
                                stringResource(R.string.details_pause_watching)
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Opcja wyłączenia danego serialu/filmu z proponowanych
                Spacer(modifier = Modifier.height(8.dp))
                val isExcludedFromRecs = media.id in excludedRecIds
                val blockColor = Color(0xFFFF6B81)
                OutlinedButton(
                    onClick = {
                        viewModel.toggleExcludeFromRecommendations(
                            mediaId = media.id,
                            title = media.title,
                            mediaType = media.mediaType,
                            posterPath = media.posterPath
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isExcludedFromRecs) blockColor.copy(alpha = 0.14f) else Color.Transparent,
                        contentColor = if (isExcludedFromRecs) blockColor else Color(0xFFA5A2AF)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = null,
                        tint = if (isExcludedFromRecs) blockColor else Color(0xFFA5A2AF),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isExcludedFromRecs) {
                            stringResource(R.string.details_excluded_restore)
                        } else {
                            stringResource(R.string.details_dont_suggest)
                        },
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.details_overview),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = media.overview.ifEmpty { stringResource(R.string.details_no_overview) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.LightGray,
                    lineHeight = 20.sp
                )
            }
        }

        // GDZIE OBEJRZEĆ (Platformy streamingowe / strony VOD)
        item(key = "watch_providers") {
            WatchProvidersSection(
                providersInfo = state.watchProviders,
                isLoading = state.isProvidersLoading,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
            )
        }

        // AKCJE DLA FILMU
        if (state.isMovie) {
            val isMovieUnreleased = media.releaseDate.length >= 10 && media.releaseDate.take(10) > todayIso
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.toggleMovieWatched() },
                        enabled = !isMovieUnreleased,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isMovieWatched) SuccessGreen else PurpleAccent,
                            disabledContainerColor = Color(0xFF332F42),
                            disabledContentColor = Color(0xFFA5A2AF)
                        )
                    ) {
                        Icon(
                            if (isMovieUnreleased) Icons.Default.Schedule
                            else if (state.isMovieWatched) Icons.Default.CheckCircle
                            else Icons.Default.Add,
                            contentDescription = null,
                            tint = if (isMovieUnreleased) Color(0xFFFFB74D) else Color.Black
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val movieLabel = when {
                            isMovieUnreleased -> "Premiera: ${media.releaseDate} (jeszcze nie wyszedł)"
                            state.movieWatchCount > 1 -> "Film obejrzany (${state.movieWatchCount}×)"
                            state.isMovieWatched -> "Film obejrzany (+${media.runtimeMinutes} min)"
                            else -> "Oznacz jako obejrzany (${media.runtimeMinutes} min)"
                        }
                        Text(
                            text = movieLabel,
                            color = if (isMovieUnreleased) Color(0xFFD5D2DF) else Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.isMovieWatched) {
                        OutlinedButton(
                            onClick = { viewModel.rewatchMovie() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PurpleAccent)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = null,
                                tint = PurpleAccent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.details_rewatch_movie, media.runtimeMinutes),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Pozostałe części serii (kolekcja TMDB, np. Shrek, Harry Potter, Władca Pierścieni)
                    if (state.collectionParts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = state.collectionName?.let {
                                "${stringResource(R.string.details_collection_parts_title)} ($it)"
                            } ?: stringResource(R.string.details_collection_parts_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.collectionParts, key = { "col_${it.id}" }) { part ->
                                val inLib = part.id in libraryIds
                                Column(
                                    modifier = Modifier
                                        .width(114.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DarkCard)
                                        .clickable { onNavigateToMedia(part.id, "movie") }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(162.dp)
                                            .background(Color(0xFF2B2836))
                                    ) {
                                        AsyncImage(
                                            model = TmdbClient.getImageUrl(part.posterPath, "w342"),
                                            contentDescription = part.displayTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (inLib) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xCC1B5E20))
                                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.details_collection_in_library),
                                                    tint = Color(0xFF81C784),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(
                                            text = part.displayTitle,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 15.sp
                                        )
                                        val yr = part.effectiveDate.take(4)
                                        if (yr.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = yr,
                                                color = Color(0xFF9C98A8),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // AKCJE DLA SERIALU (Sezony, zaznaczenie całego sezonu)
            item {
                val seasonRowState = rememberLazyListState()
                LaunchedEffect(media.id, state.selectedSeasonNumber) {
                    val targetIdx = (state.selectedSeasonNumber - 1).coerceAtLeast(0)
                    seasonRowState.animateScrollToItem(targetIdx)
                }

                Column(modifier = Modifier.padding(16.dp)) {
                    // PRZYCISK: Obejrzałem cały serial (można kliknąć wielokrotnie: 1×, 2×, 3×...)
                    Button(
                        onClick = { viewModel.markWholeSeriesWatched() },
                        enabled = !state.isMarkingWholeSeries,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.seriesWatchCount > 0) PurpleDeep else PurpleAccent
                        )
                    ) {
                        if (state.isMarkingWholeSeries) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.details_saving_all_episodes),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = if (state.seriesWatchCount > 0) Icons.Default.Replay else Icons.Default.DoneAll,
                                contentDescription = null,
                                tint = if (state.seriesWatchCount > 0) PurpleAccent else Color.Black
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (state.seriesWatchCount > 0) {
                                    "Obejrzałem cały serial jeszcze raz (${state.seriesWatchCount}×)"
                                } else {
                                    "Obejrzałem cały serial"
                                },
                                color = if (state.seriesWatchCount > 0) Color.White else Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.details_select_season),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        state = seasonRowState,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            count = media.numberOfSeasons.coerceAtLeast(1),
                            key = { idx -> "season_${idx + 1}" }
                        ) { idx ->
                            val sNum = idx + 1
                            FilterChip(
                                selected = state.selectedSeasonNumber == sNum,
                                onClick = { viewModel.selectSeason(sNum) },
                                label = { Text(stringResource(R.string.details_season_num, sNum)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PurpleAccent,
                                    selectedLabelColor = Color.Black
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = { viewModel.toggleWholeSeasonWatched() },
                        enabled = !state.isSeasonLoading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isSeasonFullyWatched) SuccessGreen else PurplePrimary
                        )
                    ) {
                        Icon(
                            if (state.isSeasonFullyWatched) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.PlaylistAddCheck,
                            contentDescription = null,
                            tint = Color.Black
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val seasonBtnText = when {
                            state.isSeasonFullyWatched && state.seasonRewatchCount > 1 ->
                                "Sezon ${state.selectedSeasonNumber} obejrzany (${state.seasonRewatchCount}×)!"
                            state.isSeasonFullyWatched ->
                                "Cały Sezon ${state.selectedSeasonNumber} obejrzany!"
                            else ->
                                "Zaznacz cały Sezon ${state.selectedSeasonNumber} jako obejrzany"
                        }
                        Text(
                            text = seasonBtnText,
                            color = Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.isSeasonFullyWatched) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { viewModel.rewatchCurrentSeason() },
                            enabled = !state.isSeasonLoading,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PurpleAccent)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = null,
                                tint = PurpleAccent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.details_rewatch_season, state.selectedSeasonNumber),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.details_tap_episode_hint),
                        color = Color(0xFF9E9AAE),
                        fontSize = 12.sp
                    )
                }
            }

            // Lista odcinków lub lokalny loader tylko dla sekcji odcinków
            if (state.isSeasonLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = PurpleAccent,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            } else {
                items(
                    items = state.seasonEpisodes,
                    key = { "s${state.selectedSeasonNumber}_e${it.episodeNumber}" }
                ) { ep ->
                    val isWatched = state.watchedEpisodeNumbers.contains(ep.episodeNumber)
                    val isEpUnreleased = !ep.airDate.isNullOrBlank() && ep.airDate.take(10) > todayIso
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clickable { viewModel.openEpisodeDetails(ep) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isEpUnreleased) Color(0xFF1C1A24) else Color(0xFF22202B)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isWatched,
                                enabled = !isEpUnreleased,
                                onCheckedChange = { viewModel.toggleEpisode(ep) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = PurpleAccent,
                                    disabledUncheckedColor = Color(0xFF555164)
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ep.episodeNumber}. ${ep.name}",
                                    color = if (isEpUnreleased) Color(0xFF9C98A8) else Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${ep.runtime ?: media.runtimeMinutes} min",
                                        color = Color(0xFF9C98A8),
                                        fontSize = 13.sp
                                    )
                                    if (!ep.airDate.isNullOrBlank()) {
                                        Text(
                                            text = if (isEpUnreleased) " • Premiera: ${ep.airDate}" else " • ${ep.airDate}",
                                            color = if (isEpUnreleased) Color(0xFFFFB74D) else Color(0xFF9C98A8),
                                            fontSize = 13.sp
                                        )
                                    }
                                    if ((ep.voteAverage ?: 0.0) > 0.0) {
                                        Text(
                                            text = " • ★ ${String.format(java.util.Locale.US, "%.1f", ep.voteAverage)}",
                                            color = PurpleAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Szczegóły odcinka",
                                tint = PurpleAccent.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // SEKCJA: Dodaj publiczny komentarz i opinię
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                HorizontalDivider(color = Color(0xFF282534), modifier = Modifier.padding(vertical = 12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.details_add_review_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    PublicBadge()
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.details_add_review_desc),
                    color = Color(0xFF9C98A8),
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = nicknameInput,
                    onValueChange = { nicknameInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_public_nick), color = Color(0xFF9C98A8)) },
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null, tint = PurpleAccent)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurpleAccent,
                        unfocusedBorderColor = Color(0xFF383446),
                        focusedContainerColor = DarkCard,
                        unfocusedContainerColor = DarkCard,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.details_rating_out_of_10, userRating.toInt()), color = PurpleAccent, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = userRating,
                        onValueChange = { userRating = it },
                        valueRange = 1f..10f,
                        steps = 8,
                        colors = SliderDefaults.colors(thumbColor = PurpleAccent, activeTrackColor = PurpleAccent)
                    )
                }
                OutlinedTextField(
                    value = newCommentText,
                    onValueChange = { newCommentText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.details_review_placeholder), color = Color.Gray) },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurpleAccent,
                        unfocusedBorderColor = Color(0xFF383446),
                        focusedContainerColor = DarkCard,
                        unfocusedContainerColor = DarkCard,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (newCommentText.isNotBlank()) {
                            viewModel.addComment(newCommentText, userRating.toInt(), nicknameInput)
                            newCommentText = ""
                        }
                    },
                    modifier = Modifier.align(Alignment.End),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.details_publish_public), color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        // SEKCJA: Komentarze społeczności i recenzje z TMDB
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = stringResource(R.string.details_comments_title, state.comments.size),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        if (state.comments.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.details_comments_empty),
                    color = Color.Gray,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        } else {
            items(state.comments, key = { it.id }) { comment ->
                CommunityCommentCard(
                    comment = comment,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    onLike = { localId, remoteId -> viewModel.likeComment(localId, remoteId) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodeDetailsBottomSheet(
    state: EpisodeDetailsUiState,
    isWatched: Boolean,
    savedNickname: String,
    onDismiss: () -> Unit,
    onToggleWatched: () -> Unit,
    onAddComment: (String, Int, String) -> Unit,
    onLikeComment: (Long?, Long?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var commentText by remember { mutableStateOf("") }
    var commentRating by remember { mutableFloatStateOf(9f) }
    var nickText by remember(savedNickname) { mutableStateOf(savedNickname) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF17151F),
        contentColor = Color.White
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Nagłówek z kadrem z odcinka
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF22202B))
                ) {
                    val stillUrl = TmdbClient.getImageUrl(state.stillPath, "w780")
                    AsyncImage(
                        model = stillUrl,
                        contentDescription = state.episodeTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                    )
                    // Znacznik SxEy
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PurpleDeep.copy(alpha = 0.92f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "S${state.seasonNumber}E${state.episodeNumber}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    // Ocena TMDB
                    if (state.voteAverage > 0.0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "★ ${String.format(java.util.Locale.US, "%.1f", state.voteAverage)}",
                                color = Color(0xFFFFC107),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                    ) {
                        Text(
                            text = state.episodeTitle,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val meta = buildList {
                            if (state.airDate.isNotBlank()) add("Emisja: ${state.airDate}")
                            if (state.runtimeMinutes > 0) add("${state.runtimeMinutes} min")
                        }.joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                color = Color(0xFFD5D2DF),
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // Przycisk Obejrzany / Oznacz jako obejrzany
            item {
                Button(
                    onClick = onToggleWatched,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isWatched) SuccessGreen else PurpleAccent
                    )
                ) {
                    Icon(
                        imageVector = if (isWatched) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isWatched) stringResource(R.string.details_episode_watched) else stringResource(R.string.details_mark_episode_watched),
                        color = Color.Black,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = PurpleAccent)
                    }
                }
            } else {
                // Opis odcinka
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = stringResource(R.string.details_episode_overview),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = state.overview.ifBlank { stringResource(R.string.details_episode_no_overview) },
                            color = Color(0xFFC8C5D4),
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }

                // Muzyka i twórcy (Kompozytor, Reżyseria, Scenariusz)
                if (state.musicAndSound.isNotEmpty() || state.directors.isNotEmpty() || state.writers.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.details_music_crew),
                                    color = PurpleAccent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )

                                if (state.musicAndSound.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            Icons.Default.MusicNote,
                                            contentDescription = null,
                                            tint = PurpleAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.details_music_sound),
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            state.musicAndSound.forEach { (name, job) ->
                                                Text(
                                                    text = "$name — $job",
                                                    color = Color(0xFFC8C5D4),
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                if (state.directors.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            Icons.Default.MovieCreation,
                                            contentDescription = null,
                                            tint = PurpleAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.details_directors),
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = state.directors.joinToString(", "),
                                                color = Color(0xFFC8C5D4),
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }

                                if (state.writers.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            Icons.Default.EditNote,
                                            contentDescription = null,
                                            tint = PurpleAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.details_writers),
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = state.writers.joinToString(", "),
                                                color = Color(0xFFC8C5D4),
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Obsada i goście specjalni ("Kto grał")
                if (state.cast.isNotEmpty()) {
                    item {
                        Column {
                            Text(
                                text = stringResource(R.string.details_cast_guests),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(state.cast, key = { "${it.name}_${it.role}" }) { person ->
                                    CastPersonCard(person = person)
                                }
                            }
                        }
                    }
                }

                // Publiczne komentarze do odcinka
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        HorizontalDivider(color = Color(0xFF282534), modifier = Modifier.padding(vertical = 6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.details_episode_comments, state.comments.size),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                            PublicBadge()
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.details_episode_comments_desc),
                            color = Color(0xFF9C98A8),
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = nickText,
                            onValueChange = { nickText = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.details_public_nick), color = Color(0xFF9C98A8)) },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = PurpleAccent) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PurpleAccent,
                                unfocusedBorderColor = Color(0xFF383446),
                                focusedContainerColor = Color(0xFF22202B),
                                unfocusedContainerColor = Color(0xFF22202B),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.details_rating_out_of_10, commentRating.toInt()), color = PurpleAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Slider(
                                value = commentRating,
                                onValueChange = { commentRating = it },
                                valueRange = 1f..10f,
                                steps = 8,
                                colors = SliderDefaults.colors(thumbColor = PurpleAccent, activeTrackColor = PurpleAccent)
                            )
                        }

                        OutlinedTextField(
                            value = commentText,
                            onValueChange = { commentText = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.details_episode_comment_placeholder), color = Color.Gray) },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PurpleAccent,
                                unfocusedBorderColor = Color(0xFF383446),
                                focusedContainerColor = Color(0xFF22202B),
                                unfocusedContainerColor = Color(0xFF22202B),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (commentText.isNotBlank()) {
                                    onAddComment(commentText, commentRating.toInt(), nickText)
                                    commentText = ""
                                }
                            },
                            modifier = Modifier.align(Alignment.End),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.details_add_public_comment), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                if (state.comments.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.details_episode_comments_empty),
                            color = Color(0xFF9C98A8),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                } else {
                    items(state.comments, key = { it.id }) { comment ->
                        CommunityCommentCard(
                            comment = comment,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            onLike = onLikeComment
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CastPersonCard(person: EpisodePersonItem) {
    Card(
        modifier = Modifier.width(104.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val photoUrl = TmdbClient.getImageUrl(person.profilePath, "w185")
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2E2A3C)),
                contentAlignment = Alignment.Center
            ) {
                if (photoUrl != null) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = person.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        tint = PurpleAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = person.name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = person.role,
                color = Color(0xFFA5A2AF),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (person.isGuest) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(PurpleAccent.copy(alpha = 0.2f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.details_guest_star),
                        color = PurpleAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PublicBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PurpleAccent.copy(alpha = 0.2f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Public,
                contentDescription = null,
                tint = PurpleAccent,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.details_public_badge),
                color = PurpleAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CommunityCommentCard(
    comment: CombinedComment,
    modifier: Modifier = Modifier,
    onLike: (Long?, Long?) -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.author,
                    color = if (comment.isLocalUser) PurpleAccent else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                if (comment.rating != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "★ ${comment.rating}/10",
                        color = Color(0xFFFFC107),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = when {
                        comment.isFromTmdb -> "Społeczność TMDB"
                        comment.remoteId != null -> "Społeczność"
                        else -> "Publiczny"
                    },
                    color = PurpleAccent.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (comment.dateString.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = comment.dateString,
                    color = Color(0xFF888496),
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = comment.content,
                color = Color(0xFFD5D2DF),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            if (comment.localId != null || comment.remoteId != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onLike(comment.localId, comment.remoteId) }
                        .background(Color(0xFF2D293B))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ThumbUp,
                        contentDescription = "Polub komentarz",
                        tint = PurpleAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.details_helpful, comment.likesCount),
                        color = Color(0xFFD5D2DF),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchProvidersSection(
    providersInfo: WatchProvidersInfo?,
    isLoading: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val openLink: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1D1B26))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = PurpleAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.details_where_to_watch),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    if (providersInfo != null && providersInfo.hasAny) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(PurplePrimary.copy(alpha = 0.25f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = providersInfo.regionCode,
                                color = PurpleAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                val link = providersInfo?.watchLink
                if (!link.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { openLink(link) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.details_website),
                            color = PurpleAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Otwórz link",
                            tint = PurpleAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                isLoading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = PurpleAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.details_providers_loading),
                            color = Color(0xFF9C98A8),
                            fontSize = 12.sp
                        )
                    }
                }

                providersInfo == null || !providersInfo.hasAny -> {
                    Text(
                        text = stringResource(R.string.details_providers_empty),
                        color = Color(0xFF9C98A8),
                        fontSize = 13.sp
                    )
                }

                else -> {
                    val watchLink = providersInfo.watchLink
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (providersInfo.subscription.isNotEmpty()) {
                            WatchProvidersGroupRow(
                                label = stringResource(R.string.details_providers_sub),
                                providers = providersInfo.subscription,
                                onProviderClick = { watchLink?.let(openLink) }
                            )
                        }
                        if (providersInfo.free.isNotEmpty()) {
                            WatchProvidersGroupRow(
                                label = stringResource(R.string.details_providers_free),
                                providers = providersInfo.free,
                                onProviderClick = { watchLink?.let(openLink) }
                            )
                        }
                        if (providersInfo.rentOrBuy.isNotEmpty()) {
                            WatchProvidersGroupRow(
                                label = stringResource(R.string.details_providers_vod),
                                providers = providersInfo.rentOrBuy,
                                onProviderClick = { watchLink?.let(openLink) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.details_providers_attr),
                        color = Color(0xFF7D798C),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchProvidersGroupRow(
    label: String,
    providers: List<WatchProviderItem>,
    onProviderClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            color = Color(0xFFB5B2C2),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(providers, key = { "${label}_${it.id}" }) { provider ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2B2738))
                        .clickable { onProviderClick() }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val logoUrl = TmdbClient.getImageUrl(provider.logoPath, "w92")
                    if (logoUrl != null) {
                        AsyncImage(
                            model = logoUrl,
                            contentDescription = provider.name,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = provider.name,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
