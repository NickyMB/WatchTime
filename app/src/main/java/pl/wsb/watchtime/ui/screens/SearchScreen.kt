package pl.wsb.watchtime.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.data.remote.model.TmdbCompany
import pl.wsb.watchtime.data.remote.model.TmdbSearchResult
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.theme.SuccessGreen
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SearchScreen(
    viewModel: WatchTimeViewModel,
    listState: LazyListState = rememberLazyListState(),
    onNavigateToMedia: (Long, String) -> Unit
) {

    val searchQuery by viewModel.searchQuery.collectAsState()
    // Lokalny synchroniczny stan pola tekstowego zapobiega przeskakiwaniu kursora w lewo podczas szybkiego pisania
    var localQuery by rememberSaveable { mutableStateOf(searchQuery) }
    val searchMode by viewModel.searchMode.collectAsState() // 0 = Tytuł, 1 = Kategoria, 2 = Studio
    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val trendingItems by viewModel.trendingItems.collectAsState()
    val recommendations by viewModel.recommendations.collectAsState()
    val libraryMedia by viewModel.libraryMedia.collectAsState()
    val dismissedDiscoveryIds by viewModel.dismissedDiscoveryIds.collectAsState()
    var discoveryFilter by rememberSaveable { mutableIntStateOf(0) } // 0 = Oba, 1 = Seriale, 2 = Filmy
    val availableGenres by viewModel.availableGenres.collectAsState()
    val selectedGenre by viewModel.selectedGenre.collectAsState()
    val studioSuggestions by viewModel.studioSuggestions.collectAsState()
    val selectedStudio by viewModel.selectedStudio.collectAsState()

    val discoveryDeck = remember(recommendations, trendingItems, libraryMedia, dismissedDiscoveryIds, discoveryFilter) {
        val libraryIds = libraryMedia.map { it.id }.toSet()
        (recommendations + trendingItems)
            .distinctBy { it.id }
            .filter { item ->
                val type = item.effectiveMediaType
                val matchesFilter = when (discoveryFilter) {
                    1 -> type == "tv"
                    2 -> type == "movie"
                    else -> type == "tv" || type == "movie"
                }
                matchesFilter && item.id !in libraryIds && item.id !in dismissedDiscoveryIds
            }
    }

    val quickStudios = remember {
        listOf(
            TmdbCompany(420L, "Marvel Studios"),
            TmdbCompany(3L, "Pixar"),
            TmdbCompany(174L, "Warner Bros."),
            TmdbCompany(41077L, "A24"),
            TmdbCompany(2L, "Walt Disney"),
            TmdbCompany(521L, "DreamWorks"),
            TmdbCompany(3268L, "HBO"),
            TmdbCompany(213L, "Netflix")
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Nagłówek "Szukaj"
        item {
            Text(
                text = stringResource(R.string.search_title),
                color = PurpleAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp
            )
        }

        // Wybór trybu wyszukiwania: Tytuł / Kategoria / Studio
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChipCustom(
                    label = "Tytuł",
                    isSelected = searchMode == 0,
                    onClick = { viewModel.setSearchMode(0) }
                )
                FilterChipCustom(
                    label = "Kategoria",
                    isSelected = searchMode == 1,
                    onClick = { viewModel.setSearchMode(1) }
                )
                FilterChipCustom(
                    label = "Studio",
                    isSelected = searchMode == 2,
                    onClick = { viewModel.setSearchMode(2) }
                )
            }
        }

        // Pasek wyszukiwania (dla trybu Tytuł i Studio)
        if (searchMode == 0 || searchMode == 2) {
            item(key = "search_input_field") {
                OutlinedTextField(
                    value = localQuery,
                    onValueChange = { newText ->
                        localQuery = newText
                        viewModel.onSearchQueryChanged(newText)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = if (searchMode == 2) {
                                "Wpisz nazwę studia (np. Pixar, A24, HBO)..."
                            } else {
                                stringResource(R.string.search_placeholder)
                            },
                            color = Color(0xFF888492),
                            fontSize = 15.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (searchMode == 2) Icons.Default.Business else Icons.Default.Search,
                            contentDescription = "Szukaj",
                            tint = Color(0xFFA5A2B0),
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    trailingIcon = {
                        if (localQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                localQuery = ""
                                viewModel.onSearchQueryChanged("")
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Wyczyść", tint = Color.Gray)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurpleAccent,
                        unfocusedBorderColor = Color(0xFF383446),
                        focusedContainerColor = Color(0xFF22202B),
                        unfocusedContainerColor = Color(0xFF22202B),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        }

        // Tryb 1: Kategoria (wybór gatunku z listy TMDB)
        if (searchMode == 1) {
            item {
                Text(
                    text = "Wybierz kategorię",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableGenres, key = { it.id }) { genre ->
                        FilterChipCustom(
                            label = genre.name,
                            isSelected = selectedGenre?.id == genre.id,
                            onClick = { viewModel.selectSearchGenre(genre) }
                        )
                    }
                }
            }
        }

        // Tryb 2: Studio (szybki wybór popularnych studiów lub wyniki wyszukiwania studiów)
        if (searchMode == 2) {
            val studiosToShow = if (studioSuggestions.isNotEmpty()) studioSuggestions else quickStudios
            item {
                Text(
                    text = if (studioSuggestions.isNotEmpty()) "Dopasowane studia" else "Popularne studia",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(studiosToShow, key = { it.id }) { studio ->
                        FilterChipCustom(
                            label = studio.name,
                            isSelected = selectedStudio?.id == studio.id,
                            onClick = { viewModel.selectStudio(studio) }
                        )
                    }
                }
            }
        }

        // Pasek postępu podczas szybkiego podpowiadania (bez ukrywania aktualnych wyników)
        if (isSearching) {
            item(key = "search_loading_bar") {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = PurpleAccent,
                    trackColor = Color(0xFF2B2836)
                )
            }
        }

        // Wyniki wyszukiwania / popularne
        if (searchResults.isNotEmpty()) {
            val headerTitle = when (searchMode) {
                1 -> selectedGenre?.let { "Kategoria: ${it.name}" }
                2 -> selectedStudio?.let { "Studio: ${it.name}" }
                else -> null
            }
            if (headerTitle != null) {
                item {
                    Text(
                        text = headerTitle,
                        color = PurpleAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }
            items(searchResults, key = { "res_${it.id}_${it.effectiveMediaType}" }) { item ->
                SearchResultCard(
                    item = item,
                    onClick = { onNavigateToMedia(item.id, item.effectiveMediaType) }
                )
            }
        } else if (searchMode == 0 && searchQuery.isBlank()) {
            // Widok proponowanych w stylu Tindera (Swipe Left = Pomiń, Swipe Right = Dodaj do biblioteki)
            item(key = "tinder_header_and_filter") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Proponowane dla Ciebie",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        if (discoveryDeck.isNotEmpty()) {
                            Text(
                                text = "${discoveryDeck.size} kart",
                                color = PurpleAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Wybór: Oba / Seriale / Filmy
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Oba", "Seriale", "Filmy").forEachIndexed { idx, label ->
                            FilterChipCustom(
                                label = label,
                                isSelected = discoveryFilter == idx,
                                onClick = { discoveryFilter = idx }
                            )
                        }
                    }
                }
            }

            if (discoveryDeck.isNotEmpty()) {
                val topCard = discoveryDeck.first()
                val nextCard = discoveryDeck.getOrNull(1)

                item(key = "tinder_swipe_deck") {
                    TinderSwipeDeck(
                        currentCard = topCard,
                        nextCard = nextCard,
                        onSwipeLeft = { viewModel.dismissDiscoveryCard(topCard.id) },
                        onSwipeRight = { viewModel.swipeRightAddToLibrary(topCard) },
                        onOpenDetails = { onNavigateToMedia(topCard.id, topCard.effectiveMediaType) }
                    )
                }

                // Opis karty widoczny po zjechaniu niżej
                item(key = "tinder_description_${topCard.id}") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Opis • ${topCard.displayTitle}",
                                color = PurpleAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = topCard.overview?.takeIf { it.isNotBlank() }
                                    ?: "Brak dostępnego opisu dla tej pozycji.",
                                color = Color(0xFFD5D2DF),
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { onNavigateToMedia(topCard.id, topCard.effectiveMediaType) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, PurpleAccent.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = PurpleAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Zobacz szczegóły i gdzie obejrzeć",
                                    color = PurpleAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "tinder_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Przejrzałeś wszystkie propozycje!",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Zmień filtr (Oba / Seriale / Filmy) lub odśwież talię kart.",
                                color = Color(0xFF9C98A8),
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = { viewModel.resetDiscoveryDeck() },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Odśwież propozycje",
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val emptyMsg = when (searchMode) {
                        1 -> "Wybierz kategorię powyżej, aby zobaczyć pasujące filmy i seriale."
                        2 -> if (searchQuery.isBlank()) "Wybierz popularne studio lub wpisz nazwę studia powyżej." else "Brak produkcji dla studia \"$searchQuery\"."
                        else -> "Brak wyników dla \"$searchQuery\""
                    }
                    Text(emptyMsg, color = Color.Gray, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: TmdbSearchResult,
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
            val posterUrl = TmdbClient.getImageUrl(item.posterPath, "w200")
            AsyncImage(
                model = posterUrl,
                contentDescription = item.displayTitle,
                modifier = Modifier
                    .size(width = 62.dp, height = 90.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2C2938)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (item.effectiveMediaType == "tv") "Serial" else "Film",
                    color = PurpleAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = null,
                        tint = Color(0xFFFFB800),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = String.format(java.util.Locale.US, "%.1f", item.voteAverage ?: 0.0),
                        color = Color.LightGray,
                        fontSize = 13.sp
                    )
                    if (item.effectiveDate.length >= 4) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = item.effectiveDate.take(4),
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TinderSwipeDeck(
    currentCard: TmdbSearchResult,
    nextCard: TmdbSearchResult?,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(currentCard.id) { Animatable(0f) }
    val swipeThreshold = 210f

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(430.dp),
            contentAlignment = Alignment.Center
        ) {
            // Kolejna karta pod spodem (podgląd)
            if (nextCard != null) {
                TinderCardContent(
                    item = nextCard,
                    swipeOffset = 0f,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val progress = (abs(offsetX.value) / swipeThreshold).coerceIn(0f, 1f)
                            val scale = 0.94f + 0.06f * progress
                            scaleX = scale
                            scaleY = scale
                            translationY = (1f - progress) * 20f
                            alpha = 0.72f + 0.28f * progress
                        }
                )
            }

            // Aktywna karta na wierzchu (Swipe Left / Swipe Right)
            TinderCardContent(
                item = currentCard,
                swipeOffset = offsetX.value,
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .graphicsLayer {
                        rotationZ = (offsetX.value / 28f).coerceIn(-18f, 18f)
                    }
                    .pointerInput(currentCard.id) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    when {
                                        offsetX.value > swipeThreshold -> {
                                            offsetX.animateTo(1100f, tween(220))
                                            onSwipeRight()
                                        }
                                        offsetX.value < -swipeThreshold -> {
                                            offsetX.animateTo(-1100f, tween(220))
                                            onSwipeLeft()
                                        }
                                        else -> {
                                            offsetX.animateTo(
                                                0f,
                                                spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    offsetX.animateTo(0f, spring())
                                }
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                scope.launch {
                                    offsetX.snapTo(offsetX.value + dragAmount)
                                }
                            }
                        )
                    }
                    .clickable { onOpenDetails() }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Przyciski akcji pod kartą: Pomiń (lewo) / Szczegóły / Dodaj (prawo)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(
                onClick = {
                    scope.launch {
                        offsetX.animateTo(-1100f, tween(240))
                        onSwipeLeft()
                    }
                },
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFF3A1F28),
                    contentColor = Color(0xFFFF6B81)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Pomiń",
                    modifier = Modifier.size(28.dp)
                )
            }

            OutlinedButton(
                onClick = onOpenDetails,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, Color(0xFF47415A)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = PurpleAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Szczegóły", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }

            FilledIconButton(
                onClick = {
                    scope.launch {
                        offsetX.animateTo(1100f, tween(240))
                        onSwipeRight()
                    }
                },
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFF1D3A2B),
                    contentColor = SuccessGreen
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = "Dodaj do biblioteki",
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun TinderCardContent(
    item: TmdbSearchResult,
    swipeOffset: Float,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF22202B)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val posterUrl = TmdbClient.getImageUrl(item.posterPath ?: item.backdropPath, "w780")
            AsyncImage(
                model = posterUrl,
                contentDescription = item.displayTitle,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Ciemny gradient na dole dla czytelności tytułu
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f),
                                Color.Black.copy(alpha = 0.92f)
                            )
                        )
                    )
            )

            // Górny pasek: Typ (Serial / Film) + Ocena TMDB
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (item.effectiveMediaType == "tv") "SERIAL" else "FILM",
                        color = PurpleAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                }

                if ((item.voteAverage ?: 0.0) > 0.0) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFB800),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = String.format(java.util.Locale.US, "%.1f", item.voteAverage),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Pieczątka DODAJ przy przesuwaniu w prawo
            if (swipeOffset > 35f) {
                val stampAlpha = ((swipeOffset - 35f) / 140f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 60.dp, start = 20.dp)
                        .graphicsLayer {
                            alpha = stampAlpha
                            rotationZ = -14f
                        }
                        .border(3.dp, SuccessGreen, RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "DODAJ ♥",
                        color = SuccessGreen,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Pieczątka POMIŃ przy przesuwaniu w lewo
            if (swipeOffset < -35f) {
                val stampAlpha = ((-swipeOffset - 35f) / 140f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 60.dp, end = 20.dp)
                        .graphicsLayer {
                            alpha = stampAlpha
                            rotationZ = 14f
                        }
                        .border(3.dp, Color(0xFFFF5252), RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "POMIŃ ✕",
                        color = Color(0xFFFF5252),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Dolny tytuł, rok i podpowiedź przewinięcia po opis
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Text(
                    text = item.displayTitle,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.effectiveDate.length >= 4) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Premiera: ${item.effectiveDate.take(4)}",
                        color = Color(0xFFD5D2DF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "◀ Pomiń   •   Dodaj ▶   •   Zjedź niżej po opis ↓",
                    color = Color(0xFFB5B2C2),
                    fontSize = 11.sp
                )
            }
        }
    }
}
