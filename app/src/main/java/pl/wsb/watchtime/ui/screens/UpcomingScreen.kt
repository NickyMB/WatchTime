package pl.wsb.watchtime.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import pl.wsb.watchtime.domain.model.UpcomingEpisodeCardItem
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.PurpleDeep
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class CalendarDayCell(
    val dayShort: String,
    val dayNumber: String,
    val monthShort: String,
    val isoDate: String
)

@Composable
fun UpcomingScreen(
    viewModel: WatchTimeViewModel,
    onNavigateToMedia: (Long, String) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    val groups by viewModel.calendarGroups.collectAsState()
    var weekOffsetDays by rememberSaveable { mutableIntStateOf(0) }
    var selectedDayIndex by rememberSaveable { mutableIntStateOf(3) } // 3 = Dzisiaj

    val episodeDatesSet = remember(groups) {
        groups.map { it.dateIso }.filter { it.isNotBlank() }.toSet()
    }

    val polishLocale = remember { Locale("pl", "PL") }
    val daysList = remember(weekOffsetDays) {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayShortNames = mapOf(
            Calendar.MONDAY to "Pon.",
            Calendar.TUESDAY to "Wt.",
            Calendar.WEDNESDAY to "Śr.",
            Calendar.THURSDAY to "Czw.",
            Calendar.FRIDAY to "Pt.",
            Calendar.SATURDAY to "Sob.",
            Calendar.SUNDAY to "Niedz."
        )
        val monthShortNames = arrayOf(
            "sty", "lut", "mar", "kwi", "maj", "cze",
            "lip", "sie", "wrz", "paź", "lis", "gru"
        )
        val base = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, weekOffsetDays - 3)
        }
        (0..5).map { idx ->
            val c = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, idx) }
            CalendarDayCell(
                dayShort = dayShortNames[c.get(Calendar.DAY_OF_WEEK)] ?: "",
                dayNumber = c.get(Calendar.DAY_OF_MONTH).toString(),
                monthShort = monthShortNames[c.get(Calendar.MONTH)],
                isoDate = isoFmt.format(c.time)
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        // Górny panel kalendarza z zaokrąglonymi dolnymi narożnikami (jak na zrzucie ekranu)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                .background(Color(0xFF17151F))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.calendar_title),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { weekOffsetDays -= 6 },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Poprzedni tydzień",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.calendar_today),
                        color = PurpleAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                weekOffsetDays = 0
                                selectedDayIndex = 3
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    IconButton(
                        onClick = { weekOffsetDays += 6 },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Następny tydzień",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 6-dniowy poziomy pasek dni
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                daysList.forEachIndexed { index, cell ->
                    val isSelected = index == selectedDayIndex
                    val hasEpisode = episodeDatesSet.contains(cell.isoDate)
                    val isPast = weekOffsetDays == 0 && index < 3

                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) PurpleDeep else Color.Transparent)
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.5.dp, PurpleAccent, RoundedCornerShape(14.dp))
                                } else Modifier
                            )
                            .clickable { selectedDayIndex = index }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = cell.dayShort,
                                color = when {
                                    isSelected -> Color.White
                                    isPast -> Color(0xFF6B6778)
                                    else -> Color(0xFFB5B2C2)
                                },
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = cell.dayNumber,
                                color = when {
                                    isSelected -> Color.White
                                    isPast -> Color(0xFF7B7788)
                                    else -> Color.White
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = cell.monthShort,
                                color = when {
                                    isSelected -> Color.White.copy(alpha = 0.9f)
                                    isPast -> Color(0xFF6B6778)
                                    else -> Color(0xFFB5B2C2)
                                },
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            if (hasEpisode) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = "Premiera",
                                    tint = PurpleAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }

        // Lista nadchodzących premier
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (groups.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Brak nadchodzących premier. Dodaj obserwowane seriale w zakładce Szukaj.",
                            color = Color(0xFF9C98A8),
                            fontSize = 15.sp
                        )
                    }
                }
            }
            groups.forEach { group ->
                item(key = "header_${group.dateIso}_${group.dateLabel}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = group.dateLabel,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF332D42))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = group.badgeLabel,
                                color = Color(0xFFD5C8F0),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                items(
                    items = group.episodes,
                    key = { "${group.dateIso}_${it.mediaId}_${it.episodeCodeAndTitle}" }
                ) { episode ->
                    EpisodeCalendarCard(
                        episode = episode,
                        onClick = { onNavigateToMedia(episode.mediaId, episode.mediaType) }
                    )
                }
            }
        }
    }
}

@Composable
fun EpisodeCalendarCard(
    episode: UpcomingEpisodeCardItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val imageUrl = TmdbClient.getImageUrl(episode.stillPath ?: episode.posterPath, "w300")
            Box(
                modifier = Modifier
                    .size(width = 100.dp, height = 62.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2C2838))
            ) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = episode.showTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                if (episode.timeBadge.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = episode.timeBadge,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.showTitle,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = episode.episodeCodeAndTitle,
                    color = Color(0xFFC8C5D4),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (episode.airTimeHint.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = episode.airTimeHint,
                            color = PurpleAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
