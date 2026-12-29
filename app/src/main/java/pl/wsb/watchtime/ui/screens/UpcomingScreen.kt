package pl.wsb.watchtime.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Movie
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.domain.model.UpcomingEpisodeCardItem
import pl.wsb.watchtime.domain.model.UpcomingGroup
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.PurpleDeep
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class MonthDayCell(
    val dayNumber: Int,
    val isoDate: String,
    val isCurrentMonth: Boolean
)

private data class DayPremiereFlags(
    val hasTv: Boolean = false,
    val hasMovie: Boolean = false,
    val count: Int = 0
)

@Composable
fun UpcomingScreen(
    viewModel: WatchTimeViewModel,
    onNavigateToMedia: (Long, String) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    val groups by viewModel.calendarGroups.collectAsState()
    val isLoading by viewModel.isCalendarLoading.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val appLocale = Locale.getDefault()

    val todayIso = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)
    }

    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var selectedDateIso by rememberSaveable { mutableStateOf<String?>(null) }
    // Domyślnie zwinięty – użytkownik może otworzyć pełny kalendarz jednym kliknięciem
    var isCalendarExpanded by rememberSaveable { mutableStateOf(false) }

    // Mapa dat ISO -> jakie typy premier (serial / film) wychodzą danego dnia
    val premiereFlagsByDate = remember(groups) {
        groups.associate { group ->
            val hasTv = group.episodes.any { it.mediaType != "movie" }
            val hasMovie = group.episodes.any { it.mediaType == "movie" }
            group.dateIso to DayPremiereFlags(hasTv = hasTv, hasMovie = hasMovie, count = group.episodes.size)
        }
    }

    val groupByDate = remember(groups) {
        groups.associateBy { it.dateIso }
    }

    // Nazwa aktualnie wyświetlanego miesiąca (np. "Grudzień 2026")
    val displayedMonthTitle = remember(monthOffset, appLocale) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
        val fmt = SimpleDateFormat("LLLL yyyy", appLocale)
        fmt.format(cal.time).replaceFirstChar { it.titlecase(appLocale) }
    }

    // Skrócone nazwy dni tygodnia zaczynając od poniedziałku (Pn, Wt, Śr, Cz, Pt, So, Nd)
    val weekdayLabels = remember(appLocale) {
        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("EE", appLocale)
        val mondayOrder = listOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
            Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
        )
        mondayOrder.map { dow ->
            cal.set(Calendar.DAY_OF_WEEK, dow)
            fmt.format(cal.time).take(2).replaceFirstChar { it.titlecase(appLocale) }
        }
    }

    // Siatka dni miesiąca (zaczynając od poniedziałku)
    val monthGridWeeks = remember(monthOffset) {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val firstOfMonth = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
        val targetMonth = firstOfMonth.get(Calendar.MONTH)
        val firstDow = firstOfMonth.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
        val leadingEmptyDays = (firstDow - Calendar.MONDAY + 7) % 7

        val startCal = (firstOfMonth.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -leadingEmptyDays)
        }

        val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = ((leadingEmptyDays + daysInMonth + 6) / 7) * 7

        val cells = (0 until totalCells).map { offset ->
            val c = (startCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
            MonthDayCell(
                dayNumber = c.get(Calendar.DAY_OF_MONTH),
                isoDate = isoFmt.format(c.time),
                isCurrentMonth = c.get(Calendar.MONTH) == targetMonth
            )
        }
        cells.chunked(7)
    }

    // Oblicz indeks w LazyColumn dla każdego group.dateIso, aby kliknięcie dnia płynnie przewijało dokładnie tam!
    val selectedHasNoPremieres = selectedDateIso != null && !groupByDate.containsKey(selectedDateIso)
    val groupScrollIndexMap = remember(groups, selectedHasNoPremieres) {
        val map = mutableMapOf<String, Int>()
        var currentIndex = if (selectedHasNoPremieres) 1 else 0
        for (group in groups) {
            map[group.dateIso] = currentIndex
            currentIndex += 1 + group.episodes.size // 1 nagłówek + N kart premier
        }
        map
    }

    fun jumpToDate(isoDate: String) {
        selectedDateIso = isoDate
        // Przełącz miesiąc w kalendarzu, jeśli docelowa data jest w innym miesiącu
        val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate) }.getOrNull()
        if (parsed != null) {
            val nowCal = Calendar.getInstance()
            val targetCal = Calendar.getInstance().apply { time = parsed }
            monthOffset = (targetCal.get(Calendar.YEAR) - nowCal.get(Calendar.YEAR)) * 12 +
                (targetCal.get(Calendar.MONTH) - nowCal.get(Calendar.MONTH))
        }
        val targetIdx = groupScrollIndexMap[isoDate]
        coroutineScope.launch {
            if (targetIdx != null) {
                listState.animateScrollToItem(targetIdx)
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }

    val selectedDayDisplayLabel = remember(selectedDateIso, appLocale) {
        val iso = selectedDateIso ?: return@remember ""
        val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso) }.getOrNull()
        if (parsed != null) {
            SimpleDateFormat("d MMM yyyy", appLocale).format(parsed)
        } else iso
    }

    // Najbliższa premiera względem wybranego dnia (do szybkiego przeskoku gdy wybrany dzień jest pusty)
    val nearestUpcomingGroup: UpcomingGroup? = remember(groups, selectedDateIso) {
        val sel = selectedDateIso ?: return@remember groups.firstOrNull()
        groups.firstOrNull { it.dateIso >= sel } ?: groups.lastOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        // Górny interaktywny panel kalendarza miesięcznego
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                .background(Color(0xFF17151F))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { isCalendarExpanded = !isCalendarExpanded }
                        .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.calendar_title),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    )
                    Icon(
                        imageVector = if (isCalendarExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = PurpleAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.calendar_today),
                        color = PurpleAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                monthOffset = 0
                                selectedDateIso = todayIso
                                val idx = groupScrollIndexMap[todayIso] ?: 0
                                coroutineScope.launch { listState.animateScrollToItem(idx) }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    if (selectedDateIso != null) {
                        Text(
                            text = "•",
                            color = Color(0xFF6B6778),
                            fontSize = 14.sp
                        )
                        Text(
                            text = stringResource(R.string.calendar_all_upcoming),
                            color = Color(0xFFB5B2C2),
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedDateIso = null
                                    coroutineScope.launch { listState.animateScrollToItem(0) }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isCalendarExpanded) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    // Nawigacja między miesiącami (< Grudzień 2026 >)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { monthOffset -= 1 },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Text(
                            text = displayedMonthTitle,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )

                        IconButton(
                            onClick = { monthOffset += 1 },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Nagłówki dni tygodnia (Pn..Nd)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekdayLabels.forEach { dow ->
                            Text(
                                text = dow,
                                color = Color(0xFF8E8A9C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Wiersze kalendarza miesięcznego z ikonkami TV/Film w dniach premier
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        monthGridWeeks.forEach { week ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                week.forEach { cell ->
                                    val flags = premiereFlagsByDate[cell.isoDate]
                                    val isToday = cell.isoDate == todayIso
                                    val isSelected = cell.isoDate == selectedDateIso
                                    val hasAny = flags != null

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    isSelected -> PurpleDeep
                                                    hasAny && cell.isCurrentMonth -> Color(0xFF231F31)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .then(
                                                when {
                                                    isSelected -> Modifier.border(1.5.dp, PurpleAccent, RoundedCornerShape(10.dp))
                                                    isToday -> Modifier.border(1.dp, PurpleAccent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                                    else -> Modifier
                                                }
                                            )
                                            .clickable {
                                                selectedDateIso = cell.isoDate
                                                val idx = groupScrollIndexMap[cell.isoDate]
                                                coroutineScope.launch {
                                                    if (idx != null) {
                                                        listState.animateScrollToItem(idx)
                                                    } else {
                                                        listState.animateScrollToItem(0)
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = cell.dayNumber.toString(),
                                                color = when {
                                                    isSelected -> Color.White
                                                    !cell.isCurrentMonth -> Color(0xFF4D495C)
                                                    isToday -> PurpleAccent
                                                    hasAny -> Color.White
                                                    else -> Color(0xFFC8C5D4)
                                                },
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected || isToday || hasAny) FontWeight.Bold else FontWeight.Normal
                                            )

                                            if (flags != null) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (flags.hasTv) {
                                                        Icon(
                                                            imageVector = Icons.Default.Tv,
                                                            contentDescription = "Serial",
                                                            tint = if (isSelected) Color.White else PurpleAccent,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                    }
                                                    if (flags.hasMovie) {
                                                        Icon(
                                                            imageVector = Icons.Default.Movie,
                                                            contentDescription = "Film",
                                                            tint = Color(0xFFFFB74D),
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                    }
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.height(13.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading && groups.isNotEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = PurpleAccent,
                trackColor = Color.Transparent
            )
        }

        // Lista nadchodzących premier (przewija się automatycznie po wybraniu dnia w kalendarzu!)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isLoading && groups.isEmpty()) {
                item(key = "calendar_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = PurpleAccent)
                    }
                }
            } else if (groups.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.calendar_empty),
                            color = Color(0xFF9C98A8),
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (selectedHasNoPremieres) {
                item(key = "selected_empty_day_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.calendar_no_premieres_on_day, selectedDayDisplayLabel),
                                color = Color(0xFFD5D2DF),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (nearestUpcomingGroup != null) {
                                TextButton(
                                    onClick = { jumpToDate(nearestUpcomingGroup.dateIso) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.calendar_jump_nearest, nearestUpcomingGroup.dateLabel),
                                        color = PurpleAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            groups.forEach { group ->
                val isGroupSelected = selectedDateIso == group.dateIso

                item(key = "header_${group.dateIso}_${group.dateLabel}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (isGroupSelected) {
                                    Modifier
                                        .background(PurpleDeep.copy(alpha = 0.45f))
                                        .border(1.dp, PurpleAccent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                } else {
                                    Modifier.padding(top = 6.dp, bottom = 2.dp)
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isGroupSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(PurpleAccent)
                                )
                            }
                            Text(
                                text = group.dateLabel,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isGroupSelected) PurpleAccent else Color(0xFF332D42))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = group.badgeLabel,
                                color = if (isGroupSelected) Color.Black else Color(0xFFD5C8F0),
                                fontSize = 12.sp,
                                fontWeight = if (isGroupSelected) FontWeight.Bold else FontWeight.Medium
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
                        isHighlighted = isGroupSelected,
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
    isHighlighted: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) {
                    Modifier.border(1.dp, PurpleAccent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                } else Modifier
            )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (episode.mediaType == "movie") Icons.Default.Movie else Icons.Default.Tv,
                        contentDescription = null,
                        tint = if (episode.mediaType == "movie") Color(0xFFFFB74D) else PurpleAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = episode.showTitle,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
