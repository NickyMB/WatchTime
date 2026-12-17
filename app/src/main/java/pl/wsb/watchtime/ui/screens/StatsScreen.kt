package pl.wsb.watchtime.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.domain.model.FriendProfileItem
import pl.wsb.watchtime.domain.model.WatchStats
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.PurpleDeep
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    viewModel: WatchTimeViewModel,
    onNavigateToMedia: (Long, String) -> Unit = { _, _ -> },
    scrollToTopTick: Int = 0
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            listState.animateScrollToItem(0)
        }
    }
    val stats by viewModel.watchStats.collectAsState()
    val monthlyBars by viewModel.monthlyWatchBars.collectAsState()
    val recentActivities by viewModel.recentActivityList.collectAsState()
    val friendsList by viewModel.friendsList.collectAsState()
    val myMediaList by viewModel.mediaProgressList.collectAsState()

    var friendCodeInput by remember { mutableStateOf("") }
    var selectedFriendForCompare by remember { mutableStateOf<FriendProfileItem?>(null) }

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
                            text = "Znajomi (Facebook / Messenger)",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }

                    Text(
                        text = "Wyślij swój profil znajomemu na Facebooku lub Messengerze i wklej jego kod poniżej, aby porównać czas i wspólne seriale. Lista znajomych zapisuje się wyłącznie lokalnie na Twoim telefonie.",
                        color = Color(0xFFA5A2AF),
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )

                    Button(
                        onClick = {
                            val inviteText = viewModel.buildFacebookInviteMessage()
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, inviteText)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "Wyślij profil przez Facebook / Messenger")
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Udostępnij profil na Facebook / Messenger",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = friendCodeInput,
                            onValueChange = { friendCodeInput = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text("Wklej kod WT1:... od znajomego", color = Color(0xFF888492), fontSize = 13.sp)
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

                    if (friendsList.isEmpty()) {
                        Text(
                            text = "Brak dodanych znajomych. Wyślij znajomemu zaproszenie na Messengerze i wklej jego kod!",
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
                                verticalAlignment = Alignment.CenterVertically
                            ) {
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
                                        text = "${WatchStats.formatMinutes(friend.totalMinutes)} • ${friend.watchedEpisodesCount} odc.",
                                        color = PurpleAccent,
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
                                        imageVector = Icons.Default.CompareArrows,
                                        contentDescription = null,
                                        tint = PurpleAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Porównaj", color = Color.White, fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = { viewModel.removeFriend(friend.friendCode) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Usuń znajomego",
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
                    text = "Porównanie: Ty vs ${friend.nickname}",
                    color = PurpleAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                )
            }

            // Porównanie czasu 1:1
            item {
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
                                text = if (iWin) "Ty 🏆" else "Ty",
                                color = Color(0xFFD9C9FF),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = WatchStats.formatMinutes(myStats.totalMinutes),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${myStats.watchedMoviesCount} filmów • ${myStats.watchedEpisodesCount} odc.",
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
                                text = WatchStats.formatMinutes(friend.totalMinutes),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${friend.watchedMoviesCount} filmów • ${friend.watchedEpisodesCount} odc.",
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
                        text = "Wspólne seriale i filmy (${sharedItems.size})",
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
                    text = "Co ogląda ${friend.nickname}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }

            val toShow = if (friendOnlyItems.isNotEmpty()) friendOnlyItems else friend.watchingItems
            if (toShow.isEmpty()) {
                item {
                    Text(
                        text = "Znajomy nie ma jeszcze zapisanych tytułów w udostępnionym profilu.",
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
