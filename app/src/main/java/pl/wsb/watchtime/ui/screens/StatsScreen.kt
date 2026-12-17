package pl.wsb.watchtime.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.wsb.watchtime.R
import pl.wsb.watchtime.domain.model.WatchStats
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    viewModel: WatchTimeViewModel
) {
    val context = LocalContext.current
    val stats by viewModel.watchStats.collectAsState()
    val monthlyBars by viewModel.monthlyWatchBars.collectAsState()
    val recentActivities by viewModel.recentActivityList.collectAsState()

    val totalMin = stats.totalMinutes
    val years = totalMin / WatchStats.MINUTES_PER_YEAR
    val afterYears = totalMin % WatchStats.MINUTES_PER_YEAR
    val months = afterYears / WatchStats.MINUTES_PER_MONTH
    val afterMonths = afterYears % WatchStats.MINUTES_PER_MONTH
    val days = afterMonths / WatchStats.MINUTES_PER_DAY
    val afterDays = afterMonths % WatchStats.MINUTES_PER_DAY
    val hours = afterDays / WatchStats.MINUTES_PER_HOUR
    val mins = afterDays % WatchStats.MINUTES_PER_HOUR

    val moviesCount = stats.watchedMoviesCount
    val episodesCount = stats.watchedEpisodesCount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Tytuł "Statystyki" + przycisk udostępniania wyniku (Share Intent)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.stats_title),
                    color = PurpleAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp
                )
                IconButton(
                    onClick = {
                        val summary = "Mój wynik w WatchTime: ${WatchStats.formatMinutes(totalMin)} " +
                            "(łącznie $totalMin min, $moviesCount filmów i $episodesCount odcinków seriali)."
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, summary)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Udostępnij wynik WatchTime"))
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Udostępnij wynik",
                        tint = PurpleAccent
                    )
                }
            }
        }

        // Duża wyśrodkowana fioletowa karta "Czas Spędzony na Oglądaniu"
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF4F388F), Color(0xFF3E2B74))
                        )
                    )
                    .padding(vertical = 26.dp, horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.stats_time_spent),
                        color = Color(0xFFD9C9FF),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val yearLabel = when {
                        years == 1 -> "rok"
                        years % 10 in 2..4 && years % 100 !in 12..14 -> "lata"
                        else -> "lat"
                    }
                    val timeUnits = buildList {
                        if (years > 0) add(years to yearLabel)
                        if (years > 0 || months > 0) add(months to "mies.")
                        if (years > 0 || months > 0 || days > 0) add(days to "dni")
                        add(hours to "godz")
                        add(mins to "min")
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        timeUnits.forEach { (value, unit) ->
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "$value",
                                    fontSize = if (timeUnits.size > 3) 32.sp else 40.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = unit,
                                    fontSize = if (timeUnits.size > 3) 15.sp else 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFFD9C9FF),
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Łącznie: $totalMin minut",
                        color = Color(0xFFCBB9F5),
                        fontSize = 14.sp
                    )
                }
            }
        }

        // Dwie mniejsze karty obok siebie: Filmy / Odcinki seriali
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Movie,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "$moviesCount",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Filmy",
                                fontSize = 13.sp,
                                color = Color(0xFFA5A2AF)
                            )
                        }
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Tv,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "$episodesCount",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Odcinki seriali",
                                fontSize = 13.sp,
                                color = Color(0xFFA5A2AF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Karta z wykresem słupkowym: Oglądanie w miesiącach (minuty)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Oglądanie w miesiącach (minuty)",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    if (monthlyBars.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Brak zapisanych seansów – wykres pojawi się po oznaczeniu pierwszego odcinka lub filmu.",
                                fontSize = 13.sp,
                                color = Color(0xFF9C98A8)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(165.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            monthlyBars.forEach { bar ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom,
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    Text(
                                        text = bar.displayValue,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PurpleAccent
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(34.dp)
                                            .height((108 * bar.normalizedHeight).coerceAtLeast(6f).dp)
                                            .clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                                            .background(PurpleAccent)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = bar.monthLabel,
                                        fontSize = 12.sp,
                                        color = Color(0xFFB3B0BE)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Nagłówek "Ostatnia aktywność"
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Ostatnia aktywność",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        if (recentActivities.isEmpty()) {
            item {
                Text(
                    text = "Brak ostatnich seansów.",
                    color = Color.Gray,
                    fontSize = 14.sp
                )
            }
        } else {
            items(recentActivities) { activity ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activity.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = activity.dateFormatted,
                                fontSize = 13.sp,
                                color = Color(0xFF9C98A8)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = PurpleAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = activity.durationFormatted,
                                color = PurpleAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
