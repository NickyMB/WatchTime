package pl.wsb.watchtime.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import pl.wsb.watchtime.data.remote.model.TmdbCompany
import pl.wsb.watchtime.data.remote.model.TmdbSearchResult
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@Composable
fun SearchScreen(
    viewModel: WatchTimeViewModel,
    scrollToTopTick: Int = 0,
    onNavigateToMedia: (Long, String) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            listState.animateScrollToItem(0)
        }
    }

    val searchQuery by viewModel.searchQuery.collectAsState()
    // Lokalny synchroniczny stan pola tekstowego zapobiega przeskakiwaniu kursora w lewo podczas szybkiego pisania
    var localQuery by rememberSaveable { mutableStateOf(searchQuery) }
    val searchMode by viewModel.searchMode.collectAsState() // 0 = Tytuł, 1 = Kategoria, 2 = Studio
    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val trendingItems by viewModel.trendingItems.collectAsState()
    val availableGenres by viewModel.availableGenres.collectAsState()
    val selectedGenre by viewModel.selectedGenre.collectAsState()
    val studioSuggestions by viewModel.studioSuggestions.collectAsState()
    val selectedStudio by viewModel.selectedStudio.collectAsState()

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
            if (trendingItems.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.search_trending),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(trendingItems, key = { "trend_${it.id}" }) { item ->
                    SearchResultCard(
                        item = item,
                        onClick = { onNavigateToMedia(item.id, item.effectiveMediaType) }
                    )
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Wpisz tytuł powyżej, aby wyszukać filmy i seriale.",
                            color = Color(0xFF8B8796),
                            fontSize = 15.sp
                        )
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
