package pl.wsb.watchtime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.export.WrappedCardExporter
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.domain.model.FriendProfileItem
import pl.wsb.watchtime.domain.model.PieSliceItem
import pl.wsb.watchtime.domain.model.ViewerTasteProfile
import pl.wsb.watchtime.domain.model.WatchStats
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.PurpleDeep
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    viewModel: WatchTimeViewModel,
    onNavigateToMedia: (Long, String) -> Unit = { _, _ -> },
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val stats by viewModel.watchStats.collectAsState()
    val monthlyBars by viewModel.monthlyWatchBars.collectAsState()
    val recentActivities by viewModel.recentActivityList.collectAsState()
    val friendsList by viewModel.friendsList.collectAsState()
    val myFriendCode by viewModel.myFriendCode.collectAsState()
    val myNickname by viewModel.userNickname.collectAsState()
    val allUsersDirectory by viewModel.allUsersDirectory.collectAsState()
    val isLoadingAllUsers by viewModel.isLoadingAllUsers.collectAsState()
    val friendSearchResults by viewModel.friendSearchResults.collectAsState()
    val isSearchingFriends by viewModel.isSearchingFriends.collectAsState()
    val myMediaList by viewModel.mediaProgressList.collectAsState()
    val isPolish = remember { java.util.Locale.getDefault().language == "pl" }
    val tasteProfile by viewModel.viewerTasteProfile.collectAsState()
    var selectedPieTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Tematyki, 1 = Aktorzy, 2 = Wykonawcy

    LaunchedEffect(Unit) {
        viewModel.syncMutualFriendsFromCloud()
    }

    var friendCodeInput by remember { mutableStateOf("") }
    var selectedFriendForCompare by remember { mutableStateOf<FriendProfileItem?>(null) }
    var showInviteFriendDialog by remember { mutableStateOf(false) }
    var showAllUsersSheet by remember { mutableStateOf(false) }
    var showWrappedDialog by remember { mutableStateOf(false) }
    var inviteFriendNameInput by remember { mutableStateOf("") }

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

    selectedFriendForCompare?.let { friend ->
        FriendCompareBottomSheet(
            friend = friend,
            myStats = stats,
            myMediaIds = myMediaList.map { it.media.id }.toSet(),
            onDismiss = { selectedFriendForCompare = null },
            onOpenMedia = { id, type ->
                selectedFriendForCompare = null
                onNavigateToMedia(id, type)
            }
        )
    }

    if (showWrappedDialog) {
        WatchTimeWrappedDialog(
            nickname = myNickname,
            friendCode = myFriendCode,
            stats = stats,
            profile = tasteProfile,
            monthlyBars = monthlyBars,
            onDismiss = { showWrappedDialog = false }
        )
    }

    if (showAllUsersSheet) {
        AllUsersDirectoryBottomSheet(
            users = allUsersDirectory,
            isLoading = isLoadingAllUsers,
            existingFriendCodes = friendsList.map { it.friendCode.uppercase() }.toSet(),
            onDismiss = { showAllUsersSheet = false },
            onAddFriend = { user -> viewModel.addFriendMutual(user) },
            onAddByCode = { code -> viewModel.addFriendFromInviteText(code) }
        )
    }

    // Okno wysyłania zaproszenia – od razu dodaje zapraszaną osobę do listy znajomych!
    if (showInviteFriendDialog) {
        AlertDialog(
            onDismissRequest = { showInviteFriendDialog = false },
            containerColor = Color(0xFF22202B),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD5D2DF),
            title = { Text(stringResource(R.string.stats_friends_invite_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.stats_friends_invite_desc),
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    OutlinedTextField(
                        value = inviteFriendNameInput,
                        onValueChange = { inviteFriendNameInput = it },
                        placeholder = { Text(stringResource(R.string.stats_friends_invite_placeholder), color = Color(0xFF888492)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PurpleAccent,
                            unfocusedBorderColor = Color(0xFF383446),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inviteFriendNameInput.isNotBlank()) {
                            viewModel.addInvitedFriendPlaceholder(inviteFriendNameInput)
                        }
                        inviteFriendNameInput = ""
                        showInviteFriendDialog = false
                        val inviteText = viewModel.buildFacebookInviteMessage()
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, inviteText)
                        }
                        context.startActivity(
                            Intent.createChooser(shareIntent, "WatchTime")
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                ) {
                    Text(stringResource(R.string.stats_friends_invite_confirm), color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showInviteFriendDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = Color(0xFFB5B2C2))
                }
            }
        )
    }

    LazyColumn(
        state = listState,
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
                        WrappedCardExporter.shareWrappedCard(
                            context = context,
                            nickname = myNickname,
                            friendCode = myFriendCode,
                            stats = stats,
                            profile = tasteProfile,
                            monthlyBars = monthlyBars
                        )
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Share WatchTime Wrapped",
                        tint = PurpleAccent
                    )
                }
            }
        }

        // Karta WatchTime Wrapped (Spotify Wrapped dla Twoich seriali i filmów)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF4A148C),
                                Color(0xFF7B1FA2),
                                Color(0xFFC2185B)
                            )
                        )
                    )
                    .clickable { showWrappedDialog = true }
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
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
                                text = "WatchTime Wrapped",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isPolish) {
                                "Zobacz swoje podsumowanie seriali i udostępnij kartę!"
                            } else {
                                "Replay your series story & share your Wrapped card!"
                            },
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isPolish) "Otwórz" else "Open",
                            color = Color(0xFF311B92),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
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
                    val yearLabel = if (isPolish) {
                        when {
                            years == 1 -> "rok"
                            years % 10 in 2..4 && years % 100 !in 12..14 -> "lata"
                            else -> "lat"
                        }
                    } else {
                        if (years == 1) "yr" else "yrs"
                    }
                    val timeUnits = buildList {
                        if (years > 0) add(years to yearLabel)
                        if (years > 0 || months > 0) add(months to if (isPolish) "mies." else "mo")
                        if (years > 0 || months > 0 || days > 0) add(days to if (isPolish) "dni" else "d")
                        add(hours to if (isPolish) "godz" else "h")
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
                        text = stringResource(R.string.stats_total_minutes, totalMin),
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
                                text = stringResource(R.string.stats_movies),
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
                                text = stringResource(R.string.stats_episodes),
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
                        text = stringResource(R.string.stats_monthly),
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
                                text = stringResource(R.string.stats_monthly_empty),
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
                            monthlyBars.take(6).forEach { bar ->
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

                        // Tabelka: Odcinki / Filmy i Godziny per miesiąc
                        Spacer(modifier = Modifier.height(20.dp))
                        HorizontalDivider(color = Color(0xFF2E2A3B), thickness = 1.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.stats_monthly_table_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Nagłówek tabeli
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF2D2A38))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.stats_table_month),
                                color = Color(0xFFB5B2C2),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1.2f)
                            )
                            Text(
                                text = stringResource(R.string.stats_table_counts),
                                color = Color(0xFFB5B2C2),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1.1f)
                            )
                            Text(
                                text = stringResource(R.string.stats_table_time),
                                color = Color(0xFFB5B2C2),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        monthlyBars.forEachIndexed { idx, bar ->
                            val hrs = bar.minutes / 60
                            val remMins = bar.minutes % 60
                            val timeStr = if (hrs > 0) "${hrs}h ${remMins}m" else "${remMins} min"
                            val countStr = buildString {
                                append("${bar.episodesCount} odc.")
                                if (bar.moviesCount > 0) append(" / ${bar.moviesCount} f.")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (idx % 2 == 0) Color(0xFF1A1822) else Color.Transparent)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = bar.monthLabel,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1.2f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = countStr,
                                    color = Color(0xFFD5D2DF),
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1.1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = timeStr,
                                    color = PurpleAccent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Karta: Sugerowany wiek oglądającego
        item(key = "viewer_age_card") {
            ViewerAgeEstimateCard(profile = tasteProfile)
        }

        // Karta: Wykres kołowy – Tematyki, Aktorzy, Wykonawcy i Wydawcy z filtrem po latach
        item(key = "taste_pie_chart_card") {
            TastePieChartCard(
                profile = tasteProfile,
                selectedTab = selectedPieTab,
                onSelectTab = { selectedPieTab = it },
                onSelectYear = { viewModel.selectProfileYear(it) },
                onOpenMedia = onNavigateToMedia
            )
        }

        // Nagłówek "Ostatnia aktywność"
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.stats_recent),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        if (recentActivities.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.stats_recent_empty),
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

        // Sekcja: Znajomi z Facebooka / Messengera (100% lokalnie na telefonie, bez serwera!)
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Group,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.stats_friends_title),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }

                    Text(
                        text = stringResource(R.string.stats_friends_desc),
                        color = Color(0xFFA5A2AF),
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )

                    // Krótki 6-znakowy unikatowy kod użytkownika + szybkie kopiowanie
                    val copiedToast = stringResource(R.string.stats_friends_code_copied, myFriendCode)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1A1822))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("WatchTime Code", myFriendCode))
                                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.stats_friends_your_code, myFriendCode),
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            letterSpacing = 1.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = PurpleAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.stats_friends_copy_code, myFriendCode),
                                color = PurpleAccent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Główny przycisk: Przeglądaj i dodaj wszystkich użytkowników WatchTime
                    Button(
                        onClick = {
                            viewModel.loadAllUsersDirectory()
                            showAllUsersSheet = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stats_friends_browse_all),
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }

                    OutlinedButton(
                        onClick = { showInviteFriendDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PurpleAccent.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = PurpleAccent,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stats_friends_send_invite),
                            color = PurpleAccent,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    // Wyszukiwarka znajomych po nicku LUB wklejenie krótkiego 6-znakowego kodu
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = friendCodeInput,
                            onValueChange = {
                                friendCodeInput = it
                                viewModel.searchFriends(it)
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    stringResource(R.string.stats_friends_paste_hint),
                                    color = Color(0xFF888492),
                                    fontSize = 12.sp
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PurpleAccent,
                                unfocusedBorderColor = Color(0xFF383446),
                                focusedContainerColor = Color(0xFF1A1822),
                                unfocusedContainerColor = Color(0xFF1A1822),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        Button(
                            onClick = {
                                if (friendCodeInput.isNotBlank()) {
                                    viewModel.addFriendFromInviteText(friendCodeInput)
                                    friendCodeInput = ""
                                    viewModel.searchFriends("")
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PurpleDeep),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = "Dodaj znajomego",
                                tint = PurpleAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Wyniki wyszukiwania innych użytkowników WatchTime (po nicku lub kodzie)
                    if (isSearchingFriends) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = PurpleAccent,
                            trackColor = Color.Transparent
                        )
                    } else if (friendCodeInput.trim().length >= 2) {
                        if (friendSearchResults.isEmpty()) {
                            Text(
                                text = stringResource(R.string.stats_friends_no_search_results),
                                color = Color(0xFF888492),
                                fontSize = 12.sp
                            )
                        } else {
                            val existingCodes = remember(friendsList) {
                                friendsList.map { it.friendCode.uppercase() }.toSet()
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                friendSearchResults.forEach { found ->
                                    val alreadyFriend = found.friendCode.uppercase() in existingCodes
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF282436))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = found.nickname,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${found.friendCode} • ${WatchStats.formatMinutesLocalized(found.totalMinutes, isPolish)}",
                                                color = Color(0xFFB5B2C2),
                                                fontSize = 11.sp
                                            )
                                        }
                                        if (alreadyFriend) {
                                            Text(
                                                text = stringResource(R.string.stats_friends_already_added),
                                                color = Color(0xFF81C784),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Button(
                                                onClick = {
                                                    viewModel.addFriendMutual(found)
                                                    friendCodeInput = ""
                                                    viewModel.searchFriends("")
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PersonAdd,
                                                    contentDescription = null,
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = stringResource(R.string.common_add),
                                                    color = Color.Black,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (friendsList.isEmpty()) {
                        Text(
                            text = stringResource(R.string.stats_friends_empty),
                            color = Color(0xFF888492),
                            fontSize = 13.sp
                        )
                    } else {
                        friendsList.forEach { friend ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1A1822))
                                    .clickable { selectedFriendForCompare = friend }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                UserAvatarCircle(
                                    nickname = friend.nickname,
                                    seedKey = friend.friendCode,
                                    photoUrl = friend.photoUrl,
                                    size = 38.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = friend.nickname,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (friend.friendCode.startsWith("INV-")) {
                                            stringResource(R.string.stats_friends_pending)
                                        } else {
                                            "${WatchStats.formatMinutesLocalized(friend.totalMinutes, isPolish)} • ${friend.watchedEpisodesCount} ${stringResource(R.string.home_ep_short)}"
                                        },
                                        color = if (friend.friendCode.startsWith("INV-")) Color(0xFFFFB74D) else PurpleAccent,
                                        fontSize = 12.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = { selectedFriendForCompare = friend },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, PurpleAccent.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                                        contentDescription = null,
                                        tint = PurpleAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.stats_friends_compare), color = Color.White, fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = { viewModel.removeFriend(friend.friendCode) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.stats_friends_remove_cd),
                                        tint = Color(0xFF888492),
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendCompareBottomSheet(
    friend: FriendProfileItem,
    myStats: WatchStats,
    myMediaIds: Set<Long>,
    onDismiss: () -> Unit,
    onOpenMedia: (Long, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sharedItems = friend.watchingItems.filter { it.id in myMediaIds }
    val friendOnlyItems = friend.watchingItems.filter { it.id !in myMediaIds }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF17151F),
        contentColor = Color.White
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.stats_friends_compare_title, friend.nickname),
                    color = PurpleAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                )
            }

            // Porównanie czasu 1:1
            item {
                val isPl = remember { java.util.Locale.getDefault().language == "pl" }
                val youLabel = stringResource(R.string.stats_friends_you)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val iWin = myStats.totalMinutes >= friend.totalMinutes
                    Card(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (iWin) PurpleDeep else Color(0xFF22202B)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = if (iWin) "$youLabel 🏆" else youLabel,
                                color = Color(0xFFD9C9FF),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = WatchStats.formatMinutesLocalized(myStats.totalMinutes, isPl),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.stats_friends_movies_eps, myStats.watchedMoviesCount, myStats.watchedEpisodesCount),
                                color = Color(0xFFC8C5D4),
                                fontSize = 12.sp
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (!iWin) PurpleDeep else Color(0xFF22202B)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = if (!iWin) "${friend.nickname} 🏆" else friend.nickname,
                                color = Color(0xFFD9C9FF),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = WatchStats.formatMinutesLocalized(friend.totalMinutes, isPl),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.stats_friends_movies_eps, friend.watchedMoviesCount, friend.watchedEpisodesCount),
                                color = Color(0xFFC8C5D4),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (sharedItems.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.stats_friends_shared, sharedItems.size),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
                items(sharedItems, key = { "shared_${it.id}" }) { item ->
                    FriendMediaRow(item = item, onClick = { onOpenMedia(item.id, item.mediaType) })
                }
            }

            item {
                Text(
                    text = stringResource(R.string.stats_friends_watching, friend.nickname),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }

            val toShow = if (friendOnlyItems.isNotEmpty()) friendOnlyItems else friend.watchingItems
            if (toShow.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.stats_friends_no_items),
                        color = Color(0xFF9C98A8),
                        fontSize = 14.sp
                    )
                }
            } else {
                items(toShow, key = { "friend_${it.id}" }) { item ->
                    FriendMediaRow(item = item, onClick = { onOpenMedia(item.id, item.mediaType) })
                }
            }
        }
    }
}

@Composable
private fun FriendMediaRow(
    item: pl.wsb.watchtime.data.remote.FriendWatchingItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = TmdbClient.getImageUrl(item.posterPath, "w200"),
                contentDescription = item.title,
                modifier = Modifier
                    .size(width = 48.dp, height = 70.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF2C2938)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val progressText = if (item.mediaType == "tv") {
                    "Postęp: ${item.watchedCount} / ${item.totalCount} odc."
                } else {
                    if (item.watchedCount > 0) "Film obejrzany (${item.watchedCount}×)" else "Film na liście"
                }
                Text(
                    text = progressText,
                    color = PurpleAccent,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private val PieChartPalette = listOf(
    Color(0xFFB388FF), // Fiolet
    Color(0xFF4DD0E1), // Cyjan
    Color(0xFFFFB74D), // Bursztyn
    Color(0xFFF06292), // Róż
    Color(0xFF81C784), // Zieleń
    Color(0xFFFF8A65), // Koral
    Color(0xFF7986CB)  // Indygo (Inne)
)

@Composable
private fun ViewerAgeEstimateCard(profile: ViewerTasteProfile) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF673AB7), PurpleAccent)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Cake,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.stats_age_title),
                    color = Color(0xFFB5B2C2),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(3.dp))
                when {
                    profile.isLoading -> {
                        Text(
                            text = stringResource(R.string.stats_age_loading),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    profile.estimatedAge == null -> {
                        Text(
                            text = stringResource(R.string.stats_age_no_data),
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.stats_age_no_data_desc),
                            color = Color(0xFF9C98A8),
                            fontSize = 12.sp
                        )
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = profile.ageRangeLabel,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.stats_age_approx, profile.estimatedAge),
                                color = PurpleAccent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                        if (profile.ageExplanation.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = profile.ageExplanation,
                                color = Color(0xFFA5A2AF),
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TastePieChartCard(
    profile: ViewerTasteProfile,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onOpenMedia: (Long, String) -> Unit
) {
    val tabs = listOf(
        stringResource(R.string.stats_profile_tab_genres),
        stringResource(R.string.stats_profile_tab_actors),
        stringResource(R.string.stats_profile_tab_creators),
        stringResource(R.string.stats_profile_tab_publishers)
    )
    val slices: List<PieSliceItem> = when (selectedTab) {
        1 -> profile.actorSlices
        2 -> profile.creatorSlices
        3 -> profile.publisherSlices
        else -> profile.genreSlices
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PieChart,
                    contentDescription = null,
                    tint = PurpleAccent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.stats_profile_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            // Filtr po latach (Wszystkie lata / 2026 / 2025 / ...)
            if (profile.availableYears.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "year_all") {
                        val active = profile.selectedYear == null
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) PurpleAccent else Color(0xFF2D2A38))
                                .clickable { onSelectYear(null) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.stats_profile_all_years),
                                color = if (active) Color.Black else Color(0xFFD5D2DF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    items(profile.availableYears, key = { "year_$it" }) { year ->
                        val active = profile.selectedYear == year
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) PurpleAccent else Color(0xFF2D2A38))
                                .clickable { onSelectYear(year) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = year.toString(),
                                color = if (active) Color.Black else Color(0xFFD5D2DF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Przełącznik: Tematyki / Aktorzy / Wykonawcy / Wydawcy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    val active = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) PurpleAccent else Color(0xFF2D2A38))
                            .clickable { onSelectTab(idx) }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (active) Color.Black else Color(0xFFD5D2DF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            when {
                profile.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = PurpleAccent, modifier = Modifier.size(28.dp))
                    }
                }
                slices.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.stats_profile_empty),
                            color = Color(0xFF9C98A8),
                            fontSize = 13.sp
                        )
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Wykres kołowy (Donut)
                        Box(
                            modifier = Modifier.size(146.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(134.dp)) {
                                val strokeWidth = 28.dp.toPx()
                                var startAngle = -90f
                                slices.forEachIndexed { index, slice ->
                                    val sweep = (slice.sharePercent / 100f) * 360f
                                    val gap = if (slices.size > 1) 2.2f else 0f
                                    drawArc(
                                        color = PieChartPalette[index % PieChartPalette.size],
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - gap).coerceAtLeast(1f),
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                                    )
                                    startAngle += sweep
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${slices.first().sharePercent.roundToInt()}%",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = slices.first().label,
                                    color = Color(0xFFB5B2C2),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 76.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        // Legenda obok wykresu
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            slices.forEachIndexed { index, slice ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(PieChartPalette[index % PieChartPalette.size])
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = slice.label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${slice.sharePercent.roundToInt()}%",
                                        color = PurpleAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Lista seriali i filmów oglądanych w wybranym roku / okresie
                    if (profile.watchedTitlesInPeriod.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(color = Color(0xFF2E2A3B), thickness = 1.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (profile.selectedYear != null) {
                                stringResource(R.string.stats_profile_watched_in_year, profile.selectedYear, profile.watchedTitlesInPeriod.size)
                            } else {
                                stringResource(R.string.stats_profile_watched_all, profile.watchedTitlesInPeriod.size)
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            profile.watchedTitlesInPeriod.take(10).forEach { titleItem ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1A1822))
                                        .clickable { onOpenMedia(titleItem.id, titleItem.mediaType) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = TmdbClient.getImageUrl(titleItem.posterPath, "w154"),
                                        contentDescription = titleItem.title,
                                        modifier = Modifier
                                            .size(width = 36.dp, height = 52.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF2C2938)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = titleItem.title,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val epShort = stringResource(R.string.home_ep_short)
                                        val movieShort = stringResource(R.string.common_movie)
                                        val countText = if (titleItem.mediaType == "tv") {
                                            "${titleItem.watchCount} $epShort"
                                        } else {
                                            "${titleItem.watchCount}× $movieShort"
                                        }
                                        Text(
                                            text = "$countText • ${WatchStats.formatMinutesLocalized(titleItem.totalMinutes)}",
                                            color = PurpleAccent,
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllUsersDirectoryBottomSheet(
    users: List<FriendProfileItem>,
    isLoading: Boolean,
    existingFriendCodes: Set<String>,
    onDismiss: () -> Unit,
    onAddFriend: (FriendProfileItem) -> Unit,
    onAddByCode: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isPl = remember { java.util.Locale.getDefault().language == "pl" }
    var filterText by remember { mutableStateOf("") }

    val filteredUsers = remember(users, filterText) {
        val q = filterText.trim().lowercase()
        if (q.isBlank()) users
        else users.filter {
            it.nickname.lowercase().contains(q) || it.friendCode.lowercase().contains(q)
        }
    }

    val avatarColors = remember {
        listOf(
            Color(0xFF7E57C2),
            Color(0xFF26A69A),
            Color(0xFFEF5350),
            Color(0xFF42A5F5),
            Color(0xFFFFA726),
            Color(0xFFEC407A)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1A1822)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Group,
                    contentDescription = null,
                    tint = PurpleAccent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.stats_friends_directory_title, filteredUsers.size),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }

            Text(
                text = stringResource(R.string.stats_friends_directory_subtitle),
                color = Color(0xFFA5A2AF),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.stats_friends_paste_hint),
                            color = Color(0xFF888492),
                            fontSize = 12.sp
                        )
                    },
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
                if (filterText.trim().length >= 5 && filteredUsers.isEmpty()) {
                    Button(
                        onClick = {
                            onAddByCode(filterText)
                            filterText = ""
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                    ) {
                        Text(stringResource(R.string.common_add), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            if (isLoading && users.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = PurpleAccent)
                }
            } else if (filteredUsers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.stats_friends_directory_empty),
                        color = Color(0xFF9C98A8),
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredUsers, key = { "dir_${it.friendCode}" }) { user ->
                        val isAlreadyFriend = user.friendCode.uppercase() in existingFriendCodes

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                UserAvatarCircle(
                                    nickname = user.nickname,
                                    seedKey = user.friendCode,
                                    photoUrl = user.photoUrl,
                                    size = 42.dp
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = user.nickname,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF312C42))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = user.friendCode,
                                                color = PurpleAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${WatchStats.formatMinutesLocalized(user.totalMinutes, isPl)} • ${stringResource(R.string.stats_friends_movies_eps, user.watchedMoviesCount, user.watchedEpisodesCount)}",
                                        color = Color(0xFFA5A2AF),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isAlreadyFriend) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E3A2A))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.stats_friends_already_added),
                                            color = Color(0xFF81C784),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Button(
                                        onClick = { onAddFriend(user) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonAdd,
                                            contentDescription = stringResource(R.string.stats_friends_add_cd),
                                            tint = Color.Black,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.common_add),
                                            color = Color.Black,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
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


@Composable
private fun UserAvatarCircle(
    nickname: String,
    seedKey: String,
    photoUrl: String?,
    size: androidx.compose.ui.unit.Dp = 40.dp
) {
    val palette = remember {
        listOf(
            Color(0xFF7E57C2),
            Color(0xFF26A69A),
            Color(0xFFEF5350),
            Color(0xFF42A5F5),
            Color(0xFFFFA726),
            Color(0xFFEC407A)
        )
    }
    val initials = remember(nickname) {
        nickname.trim()
            .split(" ", "_", ".")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
    }
    val avatarColor = palette[(seedKey.hashCode().and(0x7FFFFFFF)) % palette.size]

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColor.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = avatarColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.36f).sp
        )
        if (!photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = photoUrl,
                contentDescription = nickname,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}
