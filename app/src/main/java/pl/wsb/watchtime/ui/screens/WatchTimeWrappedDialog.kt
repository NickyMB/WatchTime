package pl.wsb.watchtime.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.export.WrappedCardExporter
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.domain.model.MonthlyWatchBar
import pl.wsb.watchtime.domain.model.ViewerTasteProfile
import pl.wsb.watchtime.domain.model.WatchStats
import pl.wsb.watchtime.ui.theme.PurpleAccent
import java.util.Calendar
import java.util.Locale

@Composable
fun WatchTimeWrappedDialog(
    nickname: String,
    friendCode: String,
    stats: WatchStats,
    profile: ViewerTasteProfile,
    monthlyBars: List<MonthlyWatchBar>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isPolish = remember { Locale.getDefault().language == "pl" }
    val year = profile.selectedYear ?: Calendar.getInstance().get(Calendar.YEAR)
    val totalSlides = 5
    var currentSlide by remember { mutableIntStateOf(0) }

    val slideGradients = remember {
        listOf(
            listOf(Color(0xFF1A0B3B), Color(0xFF5A189A), Color(0xFF9D4EDD)),
            listOf(Color(0xFF0A192F), Color(0xFF114B5F), Color(0xFF1A936F)),
            listOf(Color(0xFF2B0B2E), Color(0xFF7B1FA2), Color(0xFFE91E63)),
            listOf(Color(0xFF231123), Color(0xFF6A1B4D), Color(0xFFD84315)),
            listOf(Color(0xFF120B26), Color(0xFF3C1B75), Color(0xFF7B2CBF))
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(slideGradients[currentSlide]))
                .systemBarsPadding()
        ) {
            // Niewidoczne strefy dotyku: lewa połowa = poprzedni slajd, prawa = następny slajd
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.35f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (currentSlide > 0) currentSlide -= 1
                        }
                )
                Box(
                    modifier = Modifier
                        .weight(0.65f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (currentSlide < totalSlides - 1) currentSlide += 1
                        }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                // Paski postępu Stories na górze
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(totalSlides) { idx ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (idx <= currentSlide) Color.White else Color.White.copy(alpha = 0.28f)
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Pasek nagłówka Stories
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFFFFD54F),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "WatchTime Wrapped $year",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Treść bieżącego slajdu
                AnimatedContent(
                    targetState = currentSlide,
                    modifier = Modifier.weight(1f),
                    label = "wrapped_slide"
                ) { slide ->
                    when (slide) {
                        0 -> WrappedSlideTotalTime(nickname, stats, isPolish)
                        1 -> WrappedSlideTopTitles(profile, isPolish)
                        2 -> WrappedSlideTasteDna(profile, isPolish)
                        3 -> WrappedSlidePersonality(stats, profile, monthlyBars, isPolish)
                        else -> WrappedSlideSummary(
                            nickname = nickname,
                            friendCode = friendCode,
                            year = year,
                            stats = stats,
                            profile = profile,
                            monthlyBars = monthlyBars,
                            isPolish = isPolish,
                            onShareCard = {
                                WrappedCardExporter.shareWrappedCard(
                                    context = context,
                                    nickname = nickname,
                                    friendCode = friendCode,
                                    stats = stats,
                                    profile = profile,
                                    monthlyBars = monthlyBars
                                )
                            }
                        )
                    }
                }

                // Dolna wskazówka nawigacji / przycisk Udostępnij
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPolish) {
                            if (currentSlide < totalSlides - 1) "Dotknij po prawej, aby przejść dalej →" else "Gotowe do udostępnienia!"
                        } else {
                            if (currentSlide < totalSlides - 1) "Tap right for next slide →" else "Ready to share!"
                        },
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp
                    )
                    Text(
                        text = "${currentSlide + 1} / $totalSlides",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun WrappedSlideTotalTime(nickname: String, stats: WatchStats, isPolish: Boolean) {
    val fullDays = stats.totalMinutes / (24f * 60f)
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isPolish) "Cześć, $nickname!" else "Hey, $nickname!",
            color = Color(0xFFE0C3FC),
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isPolish) "Twój czas przed ekranem to" else "Your total screen time was",
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 18.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = WatchStats.formatMinutesLocalized(stats.totalMinutes, isPolish),
            color = Color.White,
            fontSize = 38.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            lineHeight = 44.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.3f))
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(
                text = if (isPolish) {
                    "To ${String.format(Locale.US, "%.1f", fullDays)} pełnych dób (${stats.totalMinutes} min)!"
                } else {
                    "That's ${String.format(Locale.US, "%.1f", fullDays)} full days (${stats.totalMinutes} min)!"
                },
                color = Color(0xFFFFD54F),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun WrappedSlideTopTitles(profile: ViewerTasteProfile, isPolish: Boolean) {
    val topTitles = profile.watchedTitlesInPeriod.take(5)
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isPolish) "Twoje #1 najczęściej oglądane" else "Your #1 Most Watched",
            color = Color(0xFFA7FFEB),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))
        val first = topTitles.firstOrNull()
        if (first != null) {
            AsyncImage(
                model = TmdbClient.getImageUrl(first.posterPath, "w342"),
                contentDescription = first.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 140.dp, height = 206.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = first.title,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = WatchStats.formatMinutesLocalized(first.totalMinutes, isPolish),
                color = Color(0xFFFFD54F),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            if (topTitles.size > 1) {
                Spacer(modifier = Modifier.height(20.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    topTitles.drop(1).forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "#${idx + 2}  ${item.title}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = WatchStats.formatMinutesLocalized(item.totalMinutes, isPolish),
                                color = Color(0xFFA7FFEB),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        } else {
            Text(
                text = if (isPolish) "Oznacz obejrzane seriale i filmy, aby zobaczyć swoje TOP 5!" else "Mark watched shows & movies to unlock your Top 5!",
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun WrappedSlideTasteDna(profile: ViewerTasteProfile, isPolish: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isPolish) "Twoje DNA Widza" else "Your Viewer DNA",
            color = Color(0xFFFFCDD2),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(22.dp))

        val dnaItems = listOf(
            (if (isPolish) "Ulubiony gatunek" else "Top Genre") to (profile.genreSlices.firstOrNull()?.label ?: "—"),
            (if (isPolish) "Najczęstszy aktor" else "Top Actor") to (profile.actorSlices.firstOrNull()?.label ?: "—"),
            (if (isPolish) "Ulubiony wydawca" else "Top Studio / Network") to (profile.publisherSlices.firstOrNull()?.label ?: "—"),
            (if (isPolish) "Szacowany wiek widza" else "Estimated Viewer Age") to profile.ageRangeLabel.ifBlank { "—" }
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            dnaItems.forEach { (label, value) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Text(text = label, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = value,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun WrappedSlidePersonality(
    stats: WatchStats,
    profile: ViewerTasteProfile,
    monthlyBars: List<MonthlyWatchBar>,
    isPolish: Boolean
) {
    val topGenre = profile.genreSlices.firstOrNull()?.label
    val (personaTitle, personaDesc) = WrappedCardExporter.computePersonality(stats, topGenre, isPolish)
    val peakMonth = monthlyBars.maxByOrNull { it.minutes }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isPolish) "Twój styl oglądania" else "Your Viewing Vibe",
            color = Color(0xFFFFE082),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = personaTitle,
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = personaDesc,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(26.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("${stats.watchedEpisodesCount}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.stats_episodes), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("${stats.watchedMoviesCount}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.stats_movies), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            }
        }

        if (peakMonth != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.3f))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isPolish) {
                        "Najbardziej intensywny miesiąc: ${peakMonth.monthLabel} (${WatchStats.formatMinutesLocalized(peakMonth.minutes, true)})"
                    } else {
                        "Peak watching month: ${peakMonth.monthLabel} (${WatchStats.formatMinutesLocalized(peakMonth.minutes, false)})"
                    },
                    color = Color(0xFFFFE082),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun WrappedSlideSummary(
    nickname: String,
    friendCode: String,
    year: Int,
    stats: WatchStats,
    profile: ViewerTasteProfile,
    monthlyBars: List<MonthlyWatchBar>,
    isPolish: Boolean,
    onShareCard: () -> Unit
) {
    val topGenre = profile.genreSlices.firstOrNull()?.label
    val (personaTitle, _) = WrappedCardExporter.computePersonality(stats, topGenre, isPolish)
    val top3 = profile.watchedTitlesInPeriod.take(3)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Podgląd karty do udostępnienia
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "WATCHTIME WRAPPED $year",
                    color = PurpleAccent,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = nickname,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp
                )
                Text(
                    text = WatchStats.formatMinutesLocalized(stats.totalMinutes, isPolish),
                    color = Color(0xFFFFD54F),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp
                )
                Text(
                    text = stringResource(R.string.stats_friends_movies_eps, stats.watchedMoviesCount, stats.watchedEpisodesCount),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp
                )
                if (top3.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
                    top3.forEachIndexed { idx, item ->
                        Text(
                            text = "#${idx + 1} ${item.title}",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = personaTitle, color = Color(0xFFE0C3FC), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(text = friendCode, color = PurpleAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Button(
            onClick = onShareCard,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White)
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                tint = Color(0xFF1A0B3B),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isPolish) "Udostępnij kartę Wrapped (obrazek)" else "Share Wrapped Card (Image)",
                color = Color(0xFF1A0B3B),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        }
    }
}
