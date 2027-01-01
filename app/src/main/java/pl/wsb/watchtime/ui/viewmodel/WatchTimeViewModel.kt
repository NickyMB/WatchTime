package pl.wsb.watchtime.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import pl.wsb.watchtime.data.local.AppDatabase
import pl.wsb.watchtime.data.local.entity.CommentEntity
import pl.wsb.watchtime.data.local.entity.MediaEntity
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import pl.wsb.watchtime.data.remote.FriendWatchingItem
import pl.wsb.watchtime.data.remote.SupabaseClient
import pl.wsb.watchtime.data.remote.SupabaseFriendshipDto
import pl.wsb.watchtime.data.remote.SupabaseInsertCommentRequest
import pl.wsb.watchtime.data.remote.SupabaseLikeRequest
import pl.wsb.watchtime.data.remote.SupabaseUserProfileDto
import pl.wsb.watchtime.data.remote.TmdbApiService
import pl.wsb.watchtime.data.remote.TmdbClient
import pl.wsb.watchtime.data.remote.model.*
import pl.wsb.watchtime.data.sync.ExcludedRecommendationItem
import pl.wsb.watchtime.data.sync.FacebookUserProfile
import pl.wsb.watchtime.data.sync.GoogleSyncManager
import pl.wsb.watchtime.data.sync.GoogleUserProfile
import pl.wsb.watchtime.data.sync.SyncState
import pl.wsb.watchtime.data.sync.SystemCalendarHelper
import pl.wsb.watchtime.data.update.AppUpdateManager
import pl.wsb.watchtime.data.update.AvailableUpdate
import pl.wsb.watchtime.data.update.UpdateUiState
import pl.wsb.watchtime.domain.model.*
import pl.wsb.watchtime.domain.usecase.CalculateWatchTimeUseCase
import pl.wsb.watchtime.domain.usecase.ExportCsvUseCase
import pl.wsb.watchtime.domain.usecase.MarkSeasonWatchedUseCase
import pl.wsb.watchtime.domain.usecase.RecommendationEngineUseCase
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class WatchProviderItem(
    val id: Int,
    val name: String,
    val logoPath: String?
)

data class WatchProvidersInfo(
    val regionCode: String = "PL",
    val watchLink: String? = null,
    val subscription: List<WatchProviderItem> = emptyList(),
    val free: List<WatchProviderItem> = emptyList(),
    val rentOrBuy: List<WatchProviderItem> = emptyList()
) {
    val hasAny: Boolean get() = subscription.isNotEmpty() || free.isNotEmpty() || rentOrBuy.isNotEmpty()
}

data class SelectedMediaUiState(
    val mediaEntity: MediaEntity? = null,
    val isMovie: Boolean = false,
    val selectedSeasonNumber: Int = 1,
    val seasonEpisodes: List<TmdbEpisodeSummary> = emptyList(),
    val watchedEpisodeNumbers: Set<Int> = emptySet(),
    val isSeasonFullyWatched: Boolean = false,
    val seasonRewatchCount: Int = 0,
    val seriesWatchCount: Int = 0,
    val isMarkingWholeSeries: Boolean = false,
    val isMovieWatched: Boolean = false,
    val movieWatchCount: Int = 0,
    val comments: List<CombinedComment> = emptyList(),
    val userAverageRating: Double? = null,
    val userRatingsCount: Int = 0,
    val watchProviders: WatchProvidersInfo? = null,
    val isProvidersLoading: Boolean = false,
    val collectionName: String? = null,
    val collectionParts: List<TmdbSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val isSeasonLoading: Boolean = false,
    val error: String? = null
)

class WatchTimeViewModel(
    private val database: AppDatabase,
    private val tmdbApi: TmdbApiService = TmdbClient.apiService,
    val syncManager: GoogleSyncManager
) : ViewModel() {

    private val mediaDao = database.mediaDao()
    private val watchDao = database.watchRecordDao()
    private val commentDao = database.commentDao()

    private val calculateWatchTimeUseCase = CalculateWatchTimeUseCase(watchDao)
    private val markSeasonWatchedUseCase = MarkSeasonWatchedUseCase(watchDao, tmdbApi)
    private val recommendationEngine = RecommendationEngineUseCase(mediaDao, watchDao, tmdbApi)
    private val exportCsvUseCase = ExportCsvUseCase(mediaDao, watchDao, commentDao)

    private var autoSyncJob: Job? = null
    private var recommendationsDebounceJob: Job? = null
    private var calendarLoadJob: Job? = null
    private var friendSearchJob: Job? = null
    private var searchJob: Job? = null
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, List<TmdbSearchResult>>()

    // Statystyki czasu oglądania
    val watchStats: StateFlow<WatchStats> = calculateWatchTimeUseCase.execute()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WatchStats())

    // Biblioteka użytkownika
    val libraryMedia: StateFlow<List<MediaEntity>> = mediaDao.getLibraryMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Ostatnie seanse
    val recentRecords: StateFlow<List<WatchRecordEntity>> = watchDao.getAllRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Lista postępu w serialach i filmach (dla ekranu Głównego) — O(N + M) na Dispatchers.Default
    val mediaProgressList: StateFlow<List<MediaProgressItem>> = combine(
        libraryMedia,
        recentRecords
    ) { mediaList, records ->
        val recordsByMediaId = records.groupBy { it.mediaId }
        mediaList.map { media ->
            val mediaRecords = recordsByMediaId[media.id].orEmpty()
            val watchedCount = if (media.mediaType == "tv") {
                val uniqueEpisodes = HashSet<Long>(mediaRecords.size)
                for (r in mediaRecords) {
                    uniqueEpisodes.add((r.seasonNumber.toLong() shl 32) or (r.episodeNumber.toLong() and 0xFFFFFFFFL))
                }
                uniqueEpisodes.size
            } else {
                if (mediaRecords.isNotEmpty()) 1 else 0
            }

            val totalEpisodes = if (media.mediaType == "tv") {
                if (media.numberOfEpisodes > 0) media.numberOfEpisodes else 1
            } else 1

            val progressFraction = if (totalEpisodes > 0) {
                (watchedCount.toFloat() / totalEpisodes.toFloat()).coerceIn(0f, 1f)
            } else 0f

            val furthestRecord = mediaRecords
                .asSequence()
                .filter { it.seasonNumber > 0 }
                .maxWithOrNull(compareBy<WatchRecordEntity> { it.seasonNumber }.thenBy { it.episodeNumber })

            val isPl = Locale.getDefault().language == "pl"
            val (lastText, nextText) = if (media.mediaType == "tv") {
                val fullSeriesRuns = if (totalEpisodes > 0) mediaRecords.size / totalEpisodes else 0
                if (fullSeriesRuns >= 2) {
                    (if (isPl) "Obejrzano cały serial ${fullSeriesRuns}×" else "Watched full series ${fullSeriesRuns}×") to null
                } else if (watchedCount > 0 && furthestRecord != null) {
                    val s = furthestRecord.seasonNumber
                    val e = furthestRecord.episodeNumber
                    (if (isPl) "Ostatni: S${s}E$e | Następny: S${s}E${e + 1}" else "Last: S${s}E$e | Next: S${s}E${e + 1}") to null
                } else {
                    null to (if (isPl) "Następny do obejrzenia: S1E1" else "Up next: S1E1")
                }
            } else {
                val times = mediaRecords.count { it.seasonNumber == 0 && it.episodeNumber == 0 }
                if (times > 1) (if (isPl) "Obejrzano ${times}× (${media.runtimeMinutes} min)" else "Watched ${times}× (${media.runtimeMinutes} min)") to null
                else if (times == 1) (if (isPl) "Obejrzano (${media.runtimeMinutes} min)" else "Watched (${media.runtimeMinutes} min)") to null
                else null to (if (isPl) "Do obejrzenia (${media.runtimeMinutes} min)" else "Watchlist (${media.runtimeMinutes} min)")
            }

            val latestTimestamp = mediaRecords.maxOfOrNull { it.watchedAt } ?: 0L
            val singleRuntime = media.runtimeMinutes.takeIf { it > 0 }
                ?: if (media.mediaType == "tv") 45 else 120
            val remainingEps = if (media.mediaType == "tv") {
                (totalEpisodes - watchedCount).coerceAtLeast(0)
            } else {
                if (watchedCount > 0) 0 else 1
            }
            val remainingMins = remainingEps * singleRuntime
            val nextSeason = if (media.mediaType == "tv") {
                (furthestRecord?.seasonNumber ?: 1).coerceAtLeast(1)
            } else 0
            val nextEp = if (media.mediaType == "tv") {
                (furthestRecord?.episodeNumber ?: 0) + 1
            } else 0

            MediaProgressItem(
                media = media,
                watchedEpisodesCount = watchedCount,
                totalEpisodesCount = totalEpisodes,
                lastWatchedText = lastText,
                nextEpisodeText = nextText,
                progressFraction = progressFraction,
                lastWatchedAt = latestTimestamp,
                remainingEpisodesCount = remainingEps,
                remainingMinutes = remainingMins,
                singleEpisodeMinutes = singleRuntime,
                nextSeasonNumber = nextSeason,
                nextEpisodeNumber = nextEp
            )
        }.sortedByDescending { it.lastWatchedAt }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Wyszukiwanie (Tytuł / Kategoria / Studio)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchMode = MutableStateFlow(0) // 0 = Tytuł, 1 = Kategoria, 2 = Studio
    val searchMode: StateFlow<Int> = _searchMode.asStateFlow()

    private val _searchResults = MutableStateFlow<List<TmdbSearchResult>>(emptyList())
    val searchResults: StateFlow<List<TmdbSearchResult>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _isLoadingMoreSearch = MutableStateFlow(false)
    val isLoadingMoreSearch: StateFlow<Boolean> = _isLoadingMoreSearch.asStateFlow()

    private val _hasMoreSearchPages = MutableStateFlow(false)
    val hasMoreSearchPages: StateFlow<Boolean> = _hasMoreSearchPages.asStateFlow()

    private var currentSearchPage = 1

    // Zbiór ID filmów i seriali, które użytkownik już obejrzał (do szybkiego podglądu na liście wyszukiwania)
    val watchedMediaIds: StateFlow<Set<Long>> = recentRecords
        .map { list -> list.mapTo(HashSet(list.size)) { it.mediaId } as Set<Long> }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _availableGenres = MutableStateFlow<List<TmdbGenre>>(emptyList())
    val availableGenres: StateFlow<List<TmdbGenre>> = _availableGenres.asStateFlow()

    private val _selectedGenre = MutableStateFlow<TmdbGenre?>(null)
    val selectedGenre: StateFlow<TmdbGenre?> = _selectedGenre.asStateFlow()

    private val _studioSuggestions = MutableStateFlow<List<TmdbCompany>>(emptyList())
    val studioSuggestions: StateFlow<List<TmdbCompany>> = _studioSuggestions.asStateFlow()

    private val _selectedStudio = MutableStateFlow<TmdbCompany?>(null)
    val selectedStudio: StateFlow<TmdbCompany?> = _selectedStudio.asStateFlow()

    private val _trendingItems = MutableStateFlow<List<TmdbSearchResult>>(emptyList())
    val trendingItems: StateFlow<List<TmdbSearchResult>> = _trendingItems.asStateFlow()

    // Rekomendacje "Mogą Ci się spodobać (Seriale / Filmy)" + nieskończona kolejka kart
    private val _recommendations = MutableStateFlow<List<TmdbSearchResult>>(emptyList())
    val recommendations: StateFlow<List<TmdbSearchResult>> = _recommendations.asStateFlow()

    private val _isLoadingMoreDiscovery = MutableStateFlow(false)
    val isLoadingMoreDiscovery: StateFlow<Boolean> = _isLoadingMoreDiscovery.asStateFlow()

    private var discoveryPage = 1

    // Profil widza (wykres kołowy: tematyki, aktorzy, wykonawcy, wydawcy + filtr po latach + sugerowany wiek)
    private val _selectedProfileYear = MutableStateFlow<Int?>(null)
    private val _viewerTasteProfile = MutableStateFlow(ViewerTasteProfile(isLoading = true))
    val viewerTasteProfile: StateFlow<ViewerTasteProfile> = _viewerTasteProfile.asStateFlow()

    // Karty pominięte w widoku przesuwania (Tinder-style) w zakładce Szukaj + historia do przycisku Cofnij
    private val _dismissedDiscoveryIds = MutableStateFlow<Set<Long>>(emptySet())
    val dismissedDiscoveryIds: StateFlow<Set<Long>> = _dismissedDiscoveryIds.asStateFlow()

    private val discoverySwipeHistory = ArrayDeque<Pair<TmdbSearchResult, String>>()
    private val pendingDiscoveryJobs = java.util.concurrent.ConcurrentHashMap<Long, Job>()
    private val _canUndoDiscoverySwipe = MutableStateFlow(false)
    val canUndoDiscoverySwipe: StateFlow<Boolean> = _canUndoDiscoverySwipe.asStateFlow()

    // Grupy nadchodzących odcinków (Kalendarz)
    private val _calendarGroups = MutableStateFlow<List<UpcomingGroup>>(emptyList())
    val calendarGroups: StateFlow<List<UpcomingGroup>> = _calendarGroups.asStateFlow()

    private val _isCalendarLoading = MutableStateFlow(false)
    val isCalendarLoading: StateFlow<Boolean> = _isCalendarLoading.asStateFlow()

    // Komunikat zwrotny (np. po synchronizacji, zapisie kopii, dodaniu do kalendarza)
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Słupki i tabelka oglądania w miesiącach (odcinki, filmy, minuty/godziny) — obliczane poza wątkiem głównym
    val monthlyWatchBars: StateFlow<List<MonthlyWatchBar>> = recentRecords.map { records ->
        if (records.isEmpty()) {
            emptyList()
        } else {
            val locale = Locale.getDefault()
            val format = SimpleDateFormat("MMM yyyy", locale)
            val cal = Calendar.getInstance()
            data class MonthAcc(var mins: Int = 0, var eps: Int = 0, var movies: Int = 0, var sampleTs: Long = 0L)
            val monthMap = HashMap<Int, MonthAcc>()
            for (rec in records) {
                cal.timeInMillis = rec.watchedAt
                val ymKey = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
                val acc = monthMap.getOrPut(ymKey) { MonthAcc(sampleTs = rec.watchedAt) }
                acc.mins += rec.durationMinutes
                if (rec.seasonNumber > 0) acc.eps += 1 else acc.movies += 1
            }

            val entries = monthMap.entries
                .sortedByDescending { it.key }
                .take(12)
            val maxMin = (entries.maxOfOrNull { it.value.mins } ?: 1).coerceAtLeast(1)
            entries.map { (_, acc) ->
                val month = format.format(Date(acc.sampleTs))
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                MonthlyWatchBar(
                    monthLabel = month,
                    minutes = acc.mins,
                    episodesCount = acc.eps,
                    moviesCount = acc.movies,
                    displayValue = "${acc.mins}m",
                    normalizedHeight = (acc.mins.toFloat() / maxMin.toFloat()).coerceIn(0.06f, 1.0f)
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Lista ostatnich aktywności (bez dodatkowych zapytań N+1 do Room)
    val recentActivityList: StateFlow<List<RecentActivityItem>> = combine(
        recentRecords,
        libraryMedia
    ) { records, library ->
        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        val mediaById = library.associateBy { it.id }
        records
            .take(8)
            .map { rec ->
                val media = mediaById[rec.mediaId] ?: mediaDao.getMediaByIdDirect(rec.mediaId)
                val title = if (media != null) {
                    if (media.mediaType == "tv") {
                        "${media.title} – S${rec.seasonNumber}E${rec.episodeNumber}"
                    } else {
                        media.title
                    }
                } else {
                    "Obejrzany seans"
                }
                RecentActivityItem(
                    title = title,
                    dateFormatted = dateFormat.format(Date(rec.watchedAt)),
                    durationFormatted = "+${rec.durationMinutes} min"
                )
            }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Pojedyncza ostatnia aktywność (dla kompatybilności)
    val recentActivityItem: StateFlow<RecentActivityItem?> = recentActivityList
        .map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Stan wybranego elementu w widoku szczegółów
    private val _selectedMediaState = MutableStateFlow(SelectedMediaUiState())
    val selectedMediaState: StateFlow<SelectedMediaUiState> = _selectedMediaState.asStateFlow()

    // Stan podglądu szczegółów konkretnego odcinka (obsada, muzyka, twórcy, publiczne komentarze)
    private val _episodeDetailsState = MutableStateFlow(EpisodeDetailsUiState())
    val episodeDetailsState: StateFlow<EpisodeDetailsUiState> = _episodeDetailsState.asStateFlow()

    // Stan aktualizacji z GitHub Releases
    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    // Znajomi (krótki 6-znakowy kod, katalog wszystkich użytkowników, wyszukiwanie po nicku/kodzie + obustronne dodawanie)
    val friendsList: StateFlow<List<FriendProfileItem>> = syncManager.localFriends
    val myFriendCode: StateFlow<String> = syncManager.friendCode
    private val _allUsersDirectory = MutableStateFlow<List<FriendProfileItem>>(emptyList())
    val allUsersDirectory: StateFlow<List<FriendProfileItem>> = _allUsersDirectory.asStateFlow()
    private val _isLoadingAllUsers = MutableStateFlow(false)
    val isLoadingAllUsers: StateFlow<Boolean> = _isLoadingAllUsers.asStateFlow()
    private val _friendSearchResults = MutableStateFlow<List<FriendProfileItem>>(emptyList())
    val friendSearchResults: StateFlow<List<FriendProfileItem>> = _friendSearchResults.asStateFlow()
    private val _isSearchingFriends = MutableStateFlow(false)
    val isSearchingFriends: StateFlow<Boolean> = _isSearchingFriends.asStateFlow()
    val excludedRecommendationIds: StateFlow<Set<Long>> = syncManager.excludedRecommendationIds
    val excludedRecommendations: StateFlow<List<ExcludedRecommendationItem>> = syncManager.excludedRecommendations
    val dislikedGenreCounts: StateFlow<Map<Int, Int>> = syncManager.dislikedGenreCounts

    // Synchronizacja i ustawienia
    val googleUser: StateFlow<GoogleUserProfile?> = syncManager.currentUser
    val facebookUser: StateFlow<FacebookUserProfile?> = syncManager.facebookUser
    val syncState: StateFlow<SyncState> = syncManager.syncState
    val autoSyncEnabled: StateFlow<Boolean> = syncManager.autoSyncEnabled
    val systemCalendarEnabled: StateFlow<Boolean> = syncManager.systemCalendarEnabled
    val lastSyncTime: StateFlow<Long> = syncManager.lastSyncTime
    val userNickname: StateFlow<String> = syncManager.userNickname

    init {
        loadRecommendations()
        loadTrending()
        loadGenres()
        loadCalendarUpcoming()
        performStartupAutoSync()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    /**
     * Automatyczna synchronizacja przy starcie aplikacji:
     * 1. Odświeża plakaty i liczbę odcinków seriali w bibliotece z TMDB (bez klucza od użytkownika).
     * 2. Aktualizuje nadchodzące premiery w kalendarzu.
     * 3. Wykonuje automatyczną synchronizację kopii zapasowej.
     */
    private fun performStartupAutoSync() {
        viewModelScope.launch(Dispatchers.IO) {
            // Jeśli baza jest pusta po reinstalacji, automatycznie przywróć z kopii Android Auto Backup
            val restored = syncManager.restoreFromAutoBackupIfDbEmpty()
            if (restored) {
                loadCalendarUpcoming()
                loadRecommendations()
            }
            delay(400)
            refreshLibraryMetadataFromTmdb()
            if (syncManager.autoSyncEnabled.value) {
                syncManager.performSync()
            }
            syncMutualFriendsFromCloud()
            // Sprawdź w tle, czy na GitHubie jest nowsza wersja aplikacji
            checkForAppUpdate(manual = false)
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            if (manual) {
                _updateState.value = UpdateUiState.Checking
            }
            val result = AppUpdateManager.checkForUpdate()
            result.fold(
                onSuccess = { available ->
                    if (available != null) {
                        val skipped = syncManager.getSkippedUpdateVersion()
                        if (!manual && skipped == available.latestVersion) {
                            _updateState.value = UpdateUiState.Idle
                        } else {
                            _updateState.value = UpdateUiState.UpdateAvailable(available)
                            _showUpdateDialog.value = true
                        }
                    } else if (manual) {
                        _updateState.value = UpdateUiState.UpToDate
                        _statusMessage.value = "Masz już najnowszą wersję WatchTime!"
                    }
                },
                onFailure = { err ->
                    if (manual) {
                        val msg = "Nie udało się sprawdzić aktualizacji: ${err.localizedMessage ?: "brak sieci"}"
                        _updateState.value = UpdateUiState.Error(msg)
                        _statusMessage.value = msg
                    }
                }
            )
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun skipUpdateVersion(version: String) {
        syncManager.setSkippedUpdateVersion(version)
        _showUpdateDialog.value = false
        _updateState.value = UpdateUiState.Idle
        _statusMessage.value = "Pominięto wersję v$version – przypomnimy dopiero przy kolejnej."
    }

    fun downloadAndInstallUpdate(context: Context, update: AvailableUpdate) {
        viewModelScope.launch(Dispatchers.IO) {
            // Zapisz kopię bezpieczeństwa przed instalacją aktualizacji
            syncManager.performSync()
            _updateState.value = UpdateUiState.Downloading(update, 0f)
            val result = AppUpdateManager.downloadApk(context, update.apkDownloadUrl) { progress ->
                _updateState.value = UpdateUiState.Downloading(update, progress)
            }
            result.fold(
                onSuccess = { apkFile ->
                    _updateState.value = UpdateUiState.ReadyToInstall(update, apkFile)
                    val launched = AppUpdateManager.installApk(context, apkFile)
                    if (!launched) {
                        _statusMessage.value = "Zezwól WatchTime na instalowanie aktualizacji i kliknij Zainstaluj ponownie."
                    }
                },
                onFailure = { err ->
                    val msg = "Błąd pobierania aktualizacji: ${err.localizedMessage ?: "nieznany błąd"}"
                    _updateState.value = UpdateUiState.Error(msg)
                    _statusMessage.value = msg
                }
            )
        }
    }

    private fun scheduleAutoSync() {
        recommendationsDebounceJob?.cancel()
        recommendationsDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1200)
            loadRecommendations()
        }
        if (!syncManager.autoSyncEnabled.value) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch(Dispatchers.IO) {
            delay(800)
            syncManager.performSync()
        }
    }

    fun updateMyNickname(nick: String) {
        syncManager.setUserNickname(nick)
        syncMutualFriendsFromCloud()
    }

    /**
     * Buduje wiadomość zaproszenia (do wysłania na Facebooku / Messengerze)
     * z zakodowanym tokenem profilu WT1:... – bez zapisywania znajomych na serwerze.
     */
    fun buildMyFriendToken(): String {
        val stats = watchStats.value
        val items = mediaProgressList.value.take(15).map { item ->
            FriendWatchingItem(
                id = item.media.id,
                title = item.media.title,
                mediaType = item.media.mediaType,
                posterPath = item.media.posterPath,
                watchedCount = item.watchedEpisodesCount,
                totalCount = item.totalEpisodesCount
            )
        }
        val myProfile = FriendProfileItem(
            friendCode = syncManager.friendCode.value,
            nickname = syncManager.userNickname.value,
            totalMinutes = stats.totalMinutes,
            watchedMoviesCount = stats.watchedMoviesCount,
            watchedEpisodesCount = stats.watchedEpisodesCount,
            watchingItems = items
        )
        return syncManager.encodeFriendProfileToken(myProfile)
    }

    fun buildFacebookInviteMessage(): String {
        val stats = watchStats.value
        val shortCode = syncManager.friendCode.value
        return "Hej! Dodaj mnie do znajomych w WatchTime (${WatchStats.formatMinutes(stats.totalMinutes)}).\n" +
            "Mój kod użytkownika: $shortCode\n" +
            "(Wpisz ten kod albo mój nick „${syncManager.userNickname.value}” w zakładce Statystyki -> Znajomi)\n\n" +
            "Pobierz WatchTime: https://github.com/NickyMB/WatchTime/releases/latest/download/WatchTime.apk"
    }

    /**
     * Dodaje zaproszoną osobę od razu do listy znajomych (ze statusem oczekiwania na kod zwrotny).
     * Gdy znajomy odeśle swój kod WT1:..., wpis automatycznie się zaktualizuje jego prawdziwymi danymi.
     */
    fun addInvitedFriendPlaceholder(friendName: String) {
        val cleaned = friendName.trim()
        if (cleaned.isBlank()) return
        val existingSameName = syncManager.localFriends.value.firstOrNull {
            it.nickname.equals(cleaned, ignoreCase = true)
        }
        if (existingSameName != null) return
        val placeholder = FriendProfileItem(
            friendCode = "INV-${System.currentTimeMillis() % 100000}",
            nickname = cleaned,
            totalMinutes = 0,
            watchedMoviesCount = 0,
            watchedEpisodesCount = 0,
            watchingItems = emptyList()
        )
        syncManager.saveLocalFriend(placeholder)
        _statusMessage.value = "Dodano $cleaned do znajomych (wysłano zaproszenie)!"
    }

    private fun buildCurrentUserProfileDto(): SupabaseUserProfileDto {
        val stats = watchStats.value
        val items = mediaProgressList.value.take(15).map { item ->
            FriendWatchingItem(
                id = item.media.id,
                title = item.media.title,
                mediaType = item.media.mediaType,
                posterPath = item.media.posterPath,
                watchedCount = item.watchedEpisodesCount,
                totalCount = item.totalEpisodesCount
            )
        }
        return SupabaseUserProfileDto(
            friendCode = syncManager.friendCode.value,
            nickname = syncManager.userNickname.value.ifBlank { "Widz WatchTime" },
            totalMinutes = stats.totalMinutes,
            watchedMoviesCount = stats.watchedMoviesCount,
            watchedEpisodesCount = stats.watchedEpisodesCount,
            watchingJson = Gson().toJson(items),
            photoUrl = syncManager.currentUser.value?.photoUrl
        )
    }

    private fun SupabaseUserProfileDto.toFriendProfileItem(): FriendProfileItem {
        val listType = object : TypeToken<List<FriendWatchingItem>>() {}.type
        val parsedItems = runCatching {
            Gson().fromJson<List<FriendWatchingItem>>(watchingJson, listType).orEmpty()
        }.getOrDefault(emptyList())
        return FriendProfileItem(
            friendCode = friendCode,
            nickname = nickname,
            totalMinutes = totalMinutes,
            watchedMoviesCount = watchedMoviesCount,
            watchedEpisodesCount = watchedEpisodesCount,
            watchingItems = parsedItems,
            photoUrl = photoUrl
        )
    }

    /**
     * Synchronizuje wzajemnych znajomych:
     * 1. Wysyła aktualny profil bieżącego użytkownika, aby znajomi widzieli świeże statystyki.
     * 2. Pobiera listę wzajemnych znajomych (również tych, którzy właśnie dodali nas po swojej stronie!)
     *    i automatycznie dodaje / aktualizuje ich w lokalnej liście.
     */
    fun syncMutualFriendsFromCloud() {
        val api = SupabaseClient.apiService ?: return
        val myCode = syncManager.friendCode.value.trim()
        if (myCode.length < 4) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // 1. Zaktualizuj mój profil
                runCatching { api.upsertUserProfile(buildCurrentUserProfileDto()) }

                // 2. Pobierz wszystkie moje relacje znajomości (w tym dodane przez drugą osobę!)
                val friendships = api.getFriendships("eq.$myCode")
                val friendCodes = friendships
                    .map { it.friendCode.trim() }
                    .filter { it.isNotBlank() && !it.equals(myCode, ignoreCase = true) }
                    .distinct()

                if (friendCodes.isEmpty()) return@launch

                // 3. Pobierz aktualne profile tych znajomych i zapisz lokalnie
                val inFilter = "in.(${friendCodes.joinToString(",")})"
                val profiles = api.getProfilesByCodes(inFilter)
                for (dto in profiles) {
                    val item = dto.toFriendProfileItem()
                    syncManager.localFriends.value
                        .firstOrNull {
                            it.friendCode.startsWith("INV-") &&
                                it.nickname.equals(item.nickname, ignoreCase = true)
                        }
                        ?.let { syncManager.removeLocalFriend(it.friendCode) }
                    syncManager.saveLocalFriend(item)
                }
            } catch (_: Exception) {
                // tryb offline – lokalna lista znajomych działa bez zakłóceń
            }
        }
    }

    /**
     * Pobiera katalog wszystkich zarejestrowanych użytkowników WatchTime (do ładnej listy „Dodaj znajomych”).
     */
    fun loadAllUsersDirectory() {
        val api = SupabaseClient.apiService ?: return
        val myCode = syncManager.friendCode.value.trim()
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingAllUsers.value = true
            try {
                // Upewnij się, że nasz profil jest również opublikowany w katalogu
                runCatching { api.upsertUserProfile(buildCurrentUserProfileDto()) }
                val all = api.getAllProfiles(order = "total_minutes.desc", limit = 100)
                    .filter { !it.friendCode.equals(myCode, ignoreCase = true) }
                    .map { it.toFriendProfileItem() }
                _allUsersDirectory.value = all
            } catch (_: Exception) {
                // offline – zachowaj ostatnią listę
            } finally {
                _isLoadingAllUsers.value = false
            }
        }
    }

    /**
     * Wyszukuje innych użytkowników WatchTime po nicku lub krótkim kodzie (np. K7P9M2).
     */
    fun searchFriends(query: String) {
        friendSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _friendSearchResults.value = emptyList()
            _isSearchingFriends.value = false
            return
        }
        val api = SupabaseClient.apiService ?: return
        val myCode = syncManager.friendCode.value.trim()
        friendSearchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            _isSearchingFriends.value = true
            try {
                // Oczyść znaki specjalne PostgREST z zapytania
                val safe = trimmed.replace(Regex("[(),*]"), "")
                if (safe.length < 2) {
                    _friendSearchResults.value = emptyList()
                    return@launch
                }
                val orFilter = "(nickname.ilike.*$safe*,friend_code.ilike.*$safe*)"
                val results = api.searchProfiles(orFilter = orFilter, limit = 15)
                    .filter { !it.friendCode.equals(myCode, ignoreCase = true) }
                    .map { it.toFriendProfileItem() }
                _friendSearchResults.value = results
            } catch (_: Exception) {
                _friendSearchResults.value = emptyList()
            } finally {
                _isSearchingFriends.value = false
            }
        }
    }

    /**
     * Dodaje wybranego znajomego obustronnie (A <-> B) – obie osoby od razu widzą się nawzajem na liście znajomych!
     */
    fun addFriendMutual(friend: FriendProfileItem) {
        val myCode = syncManager.friendCode.value.trim()
        if (friend.friendCode.equals(myCode, ignoreCase = true)) {
            _statusMessage.value = "To jest Twój własny profil!"
            return
        }
        syncManager.localFriends.value
            .firstOrNull {
                it.friendCode.startsWith("INV-") &&
                    it.nickname.equals(friend.nickname, ignoreCase = true)
            }
            ?.let { syncManager.removeLocalFriend(it.friendCode) }

        syncManager.saveLocalFriend(friend)
        _statusMessage.value = "Dodano znajomego: ${friend.nickname} (obustronnie – widzicie się nawzajem)!"
        scheduleAutoSync()

        val api = SupabaseClient.apiService
        if (api != null && myCode.length >= 4 && friend.friendCode.length >= 4) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    api.upsertUserProfile(buildCurrentUserProfileDto())
                    api.addFriendship(SupabaseFriendshipDto(userCode = myCode, friendCode = friend.friendCode))
                    api.addFriendship(SupabaseFriendshipDto(userCode = friend.friendCode, friendCode = myCode))
                }
            }
        }
    }

    fun addFriendFromInviteText(rawInput: String) {
        val myCode = syncManager.friendCode.value.trim()
        val parsed = syncManager.decodeFriendProfileToken(rawInput)
        if (parsed != null) {
            if (parsed.friendCode.equals(myCode, ignoreCase = true)) {
                _statusMessage.value = "To jest Twój własny profil!"
                return
            }
            val normalizedParsed = parsed.copy(
                friendCode = parsed.friendCode.removePrefix("WT-").uppercase(Locale.US)
            )
            addFriendMutual(normalizedParsed)
            val api = SupabaseClient.apiService
            if (api != null && normalizedParsed.friendCode.length >= 4) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        api.upsertUserProfile(
                            SupabaseUserProfileDto(
                                friendCode = normalizedParsed.friendCode,
                                nickname = normalizedParsed.nickname.ifBlank { "Znajomy" },
                                totalMinutes = normalizedParsed.totalMinutes,
                                watchedMoviesCount = normalizedParsed.watchedMoviesCount,
                                watchedEpisodesCount = normalizedParsed.watchedEpisodesCount,
                                watchingJson = Gson().toJson(normalizedParsed.watchingItems)
                            )
                        )
                    }
                }
            }
            return
        }

        // Obsługa krótkiego kodu (np. K7P9M2 lub starszego WT-AB12C) albo wyszukania po dokładnym nicku
        val cleaned = rawInput.trim()
        val legacyCodeMatch = Regex("WT-[A-Z0-9]{4,12}", RegexOption.IGNORE_CASE).find(cleaned)
        val shortCodeMatch = Regex("\\b[A-Z0-9]{5,8}\\b", RegexOption.IGNORE_CASE).find(cleaned)
        val candidateCode = (legacyCodeMatch?.value ?: shortCodeMatch?.value)?.uppercase(Locale.US)

        val api = SupabaseClient.apiService
        if (api != null && cleaned.length >= 2) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val found = if (candidateCode != null) {
                        val stripped = candidateCode.removePrefix("WT-")
                        if (stripped.equals(myCode, ignoreCase = true) || candidateCode.equals(myCode, ignoreCase = true)) {
                            _statusMessage.value = "To jest Twój własny kod!"
                            return@launch
                        }
                        api.getProfileByCode("eq.$stripped").firstOrNull()
                            ?: api.getProfileByCode("eq.$candidateCode").firstOrNull()
                    } else null

                    val target = found ?: run {
                        val safe = cleaned.replace(Regex("[(),*]"), "")
                        api.searchProfiles("(nickname.ilike.*$safe*,friend_code.ilike.*$safe*)", limit = 5)
                            .firstOrNull { !it.friendCode.equals(myCode, ignoreCase = true) }
                    }

                    if (target != null) {
                        val item = target.toFriendProfileItem()
                        addFriendMutual(item)
                    } else {
                        _statusMessage.value = "Nie znaleziono użytkownika „$cleaned”. Sprawdź kod lub nick."
                    }
                } catch (_: Exception) {
                    _statusMessage.value = "Brak sieci – nie udało się wyszukać znajomego."
                }
            }
            return
        }

        _statusMessage.value = "Wpisz nick lub krótki 6-znakowy kod znajomego (np. K7P9M2)."
    }

    fun removeFriend(friendCode: String) {
        syncManager.removeLocalFriend(friendCode)
        val myCode = syncManager.friendCode.value.trim()
        val api = SupabaseClient.apiService
        if (api != null && myCode.length >= 4 && friendCode.length >= 4) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    api.deleteFriendship(
                        userCodeFilter = "eq.$myCode",
                        friendCodeFilter = "eq.$friendCode"
                    )
                }
            }
        }
        _statusMessage.value = "Usunięto znajomego z listy."
        scheduleAutoSync()
    }

    private suspend fun refreshLibraryMetadataFromTmdb() {
        try {
            val library = mediaDao.getLibraryMediaDirect()
            // Równoległe odświeżanie w paczkach po 6 tytułów + zapis do Room wyłącznie przy realnej zmianie
            for (chunk in library.chunked(6)) {
                coroutineScope {
                    chunk.map { item ->
                        async {
                            try {
                                val updated = if (item.mediaType == "tv") {
                                    val details = tmdbApi.getTvDetails(item.id)
                                    item.copy(
                                        posterPath = details.posterPath ?: item.posterPath,
                                        backdropPath = details.backdropPath ?: item.backdropPath,
                                        numberOfSeasons = details.numberOfSeasons ?: item.numberOfSeasons,
                                        numberOfEpisodes = details.numberOfEpisodes ?: item.numberOfEpisodes,
                                        overview = details.overview?.takeIf { it.isNotBlank() } ?: item.overview,
                                        voteAverage = details.voteAverage ?: item.voteAverage
                                    )
                                } else {
                                    val details = tmdbApi.getMovieDetails(item.id)
                                    item.copy(
                                        posterPath = details.posterPath ?: item.posterPath,
                                        backdropPath = details.backdropPath ?: item.backdropPath,
                                        runtimeMinutes = details.runtime ?: item.runtimeMinutes,
                                        overview = details.overview?.takeIf { it.isNotBlank() } ?: item.overview,
                                        voteAverage = details.voteAverage ?: item.voteAverage
                                    )
                                }
                                if (updated != item) {
                                    mediaDao.updateMedia(updated)
                                }
                            } catch (_: Exception) {
                                // offline lub brak zmian dla pojedynczego tytułu
                            }
                        }
                    }.awaitAll()
                }
            }
        } catch (_: Exception) {
            // ignoruj brak sieci
        }
    }

    fun setSearchMode(mode: Int) {
        _searchMode.value = mode
        _searchResults.value = emptyList()
        _studioSuggestions.value = emptyList()
        if (mode == 1 && _availableGenres.value.isEmpty()) {
            loadGenres()
        }
        if (mode == 0 && _searchQuery.value.trim().length >= 2) {
            onSearchQueryChanged(_searchQuery.value)
        } else if (mode == 2 && _searchQuery.value.trim().length >= 2) {
            onSearchQueryChanged(_searchQuery.value)
        }
    }

    private fun loadGenres() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (movieGenres, tvGenres) = coroutineScope {
                    val m = async { tmdbApi.getMovieGenres().genres }
                    val t = async { tmdbApi.getTvGenres().genres }
                    m.await() to t.await()
                }
                _availableGenres.value = (tvGenres + movieGenres)
                    .distinctBy { it.id }
                    .sortedBy { it.name }
            } catch (_: Exception) {
                // fallback podstawowe kategorie TMDB
                _availableGenres.value = listOf(
                    TmdbGenre(28, "Akcja"),
                    TmdbGenre(16, "Animacja"),
                    TmdbGenre(18, "Dramat"),
                    TmdbGenre(14, "Fantasy"),
                    TmdbGenre(27, "Horror"),
                    TmdbGenre(35, "Komedia"),
                    TmdbGenre(80, "Kryminał"),
                    TmdbGenre(878, "Sci-Fi"),
                    TmdbGenre(53, "Thriller")
                )
            }
        }
    }

    fun selectSearchGenre(genre: TmdbGenre) {
        _selectedGenre.value = genre
        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _isSearching.value = true
            try {
                val (tvRes, movieRes) = coroutineScope {
                    val tvDef = async {
                        try {
                            tmdbApi.discoverTvByGenres(genre.id.toString()).results.map { it.copy(mediaType = "tv") }
                        } catch (_: Exception) { emptyList() }
                    }
                    val movieDef = async {
                        try {
                            tmdbApi.discoverMoviesByGenres(genre.id.toString()).results.map { it.copy(mediaType = "movie") }
                        } catch (_: Exception) { emptyList() }
                    }
                    tvDef.await() to movieDef.await()
                }

                // Przeplatamy seriale i filmy, sortując po ocenie/popularności
                val merged = mutableListOf<TmdbSearchResult>()
                val maxSize = maxOf(tvRes.size, movieRes.size)
                for (i in 0 until maxSize) {
                    if (i < tvRes.size) merged.add(tvRes[i])
                    if (i < movieRes.size) merged.add(movieRes[i])
                }
                val deduped = merged.distinctBy { "${it.effectiveMediaType}_${it.id}" }
                currentSearchPage = 1
                _hasMoreSearchPages.value = deduped.isNotEmpty()
                _searchResults.value = deduped
            } catch (_: Exception) {
                _searchResults.value = emptyList()
                _hasMoreSearchPages.value = false
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun selectStudio(studio: TmdbCompany) {
        _selectedStudio.value = studio
        _studioSuggestions.value = emptyList()
        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _isSearching.value = true
            try {
                val (movies, tv) = coroutineScope {
                    val movieDef = async {
                        try {
                            tmdbApi.discoverMoviesByCompany(studio.id).results.map { it.copy(mediaType = "movie") }
                        } catch (_: Exception) { emptyList() }
                    }
                    val tvDef = async {
                        try {
                            tmdbApi.discoverTvByCompany(studio.id).results.map { it.copy(mediaType = "tv") }
                        } catch (_: Exception) { emptyList() }
                    }
                    movieDef.await() to tvDef.await()
                }

                val merged = mutableListOf<TmdbSearchResult>()
                val maxSize = maxOf(movies.size, tv.size)
                for (i in 0 until maxSize) {
                    if (i < tv.size) merged.add(tv[i])
                    if (i < movies.size) merged.add(movies[i])
                }
                val deduped = merged.distinctBy { "${it.effectiveMediaType}_${it.id}" }
                currentSearchPage = 1
                _hasMoreSearchPages.value = deduped.isNotEmpty()
                _searchResults.value = deduped
            } catch (_: Exception) {
                _searchResults.value = emptyList()
                _hasMoreSearchPages.value = false
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        searchJob?.cancel()
        val trimmed = newQuery.trim()

        if (_searchMode.value == 2) {
            // Tryb wyszukiwania po studiu
            _selectedStudio.value = null
            if (trimmed.length >= 2) {
                searchJob = viewModelScope.launch(Dispatchers.IO) {
                    delay(100)
                    _isSearching.value = true
                    try {
                        val companies = tmdbApi.searchCompanies(trimmed).results.take(10)
                        _studioSuggestions.value = companies
                        if (companies.isNotEmpty()) {
                            val top = companies.first()
                            _selectedStudio.value = top
                            val (movies, tv) = coroutineScope {
                                val movieDef = async {
                                    try {
                                        tmdbApi.discoverMoviesByCompany(top.id).results.map { it.copy(mediaType = "movie") }
                                    } catch (_: Exception) { emptyList() }
                                }
                                val tvDef = async {
                                    try {
                                        tmdbApi.discoverTvByCompany(top.id).results.map { it.copy(mediaType = "tv") }
                                    } catch (_: Exception) { emptyList() }
                                }
                                movieDef.await() to tvDef.await()
                            }
                            val merged = mutableListOf<TmdbSearchResult>()
                            val maxSize = maxOf(movies.size, tv.size)
                            for (i in 0 until maxSize) {
                                if (i < tv.size) merged.add(tv[i])
                                if (i < movies.size) merged.add(movies[i])
                            }
                            val deduped = merged.distinctBy { "${it.effectiveMediaType}_${it.id}" }
                            currentSearchPage = 1
                            _hasMoreSearchPages.value = deduped.isNotEmpty()
                            _searchResults.value = deduped
                        } else {
                            _searchResults.value = emptyList()
                            _hasMoreSearchPages.value = false
                        }
                    } catch (_: Exception) {
                        _studioSuggestions.value = emptyList()
                        _searchResults.value = emptyList()
                        _hasMoreSearchPages.value = false
                    } finally {
                        _isSearching.value = false
                    }
                }
            } else {
                _studioSuggestions.value = emptyList()
                _searchResults.value = emptyList()
                _hasMoreSearchPages.value = false
                _isSearching.value = false
            }
            return
        }

        if (trimmed.length >= 2) {
            val cacheKey = trimmed.lowercase()
            searchCache[cacheKey]?.let { cached ->
                currentSearchPage = 1
                _hasMoreSearchPages.value = cached.size >= 10
                _searchResults.value = cached
                _isSearching.value = false
                return
            }
            searchJob = viewModelScope.launch(Dispatchers.IO) {
                delay(100)
                _isSearching.value = true
                try {
                    val response = tmdbApi.searchMulti(trimmed, page = 1)
                    val filtered = response.results.filter {
                        it.mediaType == "movie" || it.mediaType == "tv"
                    }
                    searchCache[cacheKey] = filtered
                    currentSearchPage = 1
                    _hasMoreSearchPages.value = response.page < response.totalPages
                    _searchResults.value = filtered
                } catch (_: Exception) {
                    _searchResults.value = emptyList()
                    _hasMoreSearchPages.value = false
                } finally {
                    _isSearching.value = false
                }
            }
        } else {
            _searchResults.value = emptyList()
            _hasMoreSearchPages.value = false
            _isSearching.value = false
        }
    }

    /**
     * Ładuje kolejną stronę wyników wyszukiwania (infinite scroll / pociągnięcie w górę na dole listy).
     */
    fun loadMoreSearchResults() {
        if (_isLoadingMoreSearch.value || _isSearching.value || !_hasMoreSearchPages.value) return
        val nextPage = currentSearchPage + 1
        val mode = _searchMode.value

        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMoreSearch.value = true
            try {
                val newItems: List<TmdbSearchResult>
                var moreAvailable = false

                when (mode) {
                    0 -> {
                        val trimmed = _searchQuery.value.trim()
                        if (trimmed.length < 2) {
                            _hasMoreSearchPages.value = false
                            return@launch
                        }
                        val resp = tmdbApi.searchMulti(trimmed, page = nextPage)
                        newItems = resp.results.filter { it.mediaType == "movie" || it.mediaType == "tv" }
                        moreAvailable = resp.page < resp.totalPages && newItems.isNotEmpty()
                    }
                    1 -> {
                        val genre = _selectedGenre.value ?: run {
                            _hasMoreSearchPages.value = false
                            return@launch
                        }
                        val (tvResp, movieResp) = coroutineScope {
                            val tvDef = async {
                                try {
                                    tmdbApi.discoverTvByGenres(genre.id.toString(), page = nextPage)
                                } catch (_: Exception) { null }
                            }
                            val movieDef = async {
                                try {
                                    tmdbApi.discoverMoviesByGenres(genre.id.toString(), page = nextPage)
                                } catch (_: Exception) { null }
                            }
                            tvDef.await() to movieDef.await()
                        }
                        val tvRes = tvResp?.results.orEmpty().map { it.copy(mediaType = "tv") }
                        val movieRes = movieResp?.results.orEmpty().map { it.copy(mediaType = "movie") }
                        val merged = mutableListOf<TmdbSearchResult>()
                        val maxSize = maxOf(tvRes.size, movieRes.size)
                        for (i in 0 until maxSize) {
                            if (i < tvRes.size) merged.add(tvRes[i])
                            if (i < movieRes.size) merged.add(movieRes[i])
                        }
                        newItems = merged
                        moreAvailable = (tvResp != null && tvResp.page < tvResp.totalPages) ||
                            (movieResp != null && movieResp.page < movieResp.totalPages)
                    }
                    2 -> {
                        val studio = _selectedStudio.value ?: run {
                            _hasMoreSearchPages.value = false
                            return@launch
                        }
                        val (tvResp, movieResp) = coroutineScope {
                            val tvDef = async {
                                try {
                                    tmdbApi.discoverTvByCompany(studio.id, page = nextPage)
                                } catch (_: Exception) { null }
                            }
                            val movieDef = async {
                                try {
                                    tmdbApi.discoverMoviesByCompany(studio.id, page = nextPage)
                                } catch (_: Exception) { null }
                            }
                            tvDef.await() to movieDef.await()
                        }
                        val tvRes = tvResp?.results.orEmpty().map { it.copy(mediaType = "tv") }
                        val movieRes = movieResp?.results.orEmpty().map { it.copy(mediaType = "movie") }
                        val merged = mutableListOf<TmdbSearchResult>()
                        val maxSize = maxOf(tvRes.size, movieRes.size)
                        for (i in 0 until maxSize) {
                            if (i < tvRes.size) merged.add(tvRes[i])
                            if (i < movieRes.size) merged.add(movieRes[i])
                        }
                        newItems = merged
                        moreAvailable = (tvResp != null && tvResp.page < tvResp.totalPages) ||
                            (movieResp != null && movieResp.page < movieResp.totalPages)
                    }
                    else -> {
                        newItems = emptyList()
                    }
                }

                if (newItems.isNotEmpty()) {
                    currentSearchPage = nextPage
                    _searchResults.update { existing ->
                        (existing + newItems).distinctBy { "${it.effectiveMediaType}_${it.id}" }
                    }
                }
                _hasMoreSearchPages.value = moreAvailable && newItems.isNotEmpty()
            } catch (_: Exception) {
                _hasMoreSearchPages.value = false
            } finally {
                _isLoadingMoreSearch.value = false
            }
        }
    }

    /**
     * Szybkie oznaczenie filmu lub serialu jako obejrzanego bezpośrednio z listy wyszukiwania (bez wchodzenia w kartę).
     */
    fun quickMarkSearchItemWatched(item: TmdbSearchResult): Job? {
        if (isUnreleasedDate(item.effectiveDate)) {
            _statusMessage.value = "„${item.displayTitle}” nie miał jeszcze premiery (${item.effectiveDate})."
            return null
        }
        return viewModelScope.launch(Dispatchers.IO) {
            try {
                val isMovie = item.effectiveMediaType == "movie"
                var entity = mediaDao.getMediaByIdDirect(item.id)
                if (entity == null) {
                    entity = try {
                        if (isMovie) {
                            val d = tmdbApi.getMovieDetails(item.id)
                            MediaEntity(
                                id = d.id,
                                title = d.title,
                                mediaType = "movie",
                                posterPath = d.posterPath ?: item.posterPath,
                                backdropPath = d.backdropPath ?: item.backdropPath,
                                overview = d.overview ?: item.overview.orEmpty(),
                                releaseDate = d.releaseDate ?: item.effectiveDate,
                                runtimeMinutes = d.runtime ?: 120,
                                numberOfSeasons = 0,
                                numberOfEpisodes = 0,
                                genres = d.genres?.joinToString { it.name }.orEmpty(),
                                voteAverage = d.voteAverage ?: (item.voteAverage ?: 0.0),
                                inLibrary = true
                            )
                        } else {
                            val d = tmdbApi.getTvDetails(item.id)
                            MediaEntity(
                                id = d.id,
                                title = d.name,
                                mediaType = "tv",
                                posterPath = d.posterPath ?: item.posterPath,
                                backdropPath = d.backdropPath ?: item.backdropPath,
                                overview = d.overview ?: item.overview.orEmpty(),
                                releaseDate = d.firstAirDate ?: item.effectiveDate,
                                runtimeMinutes = d.episodeRunTime?.firstOrNull() ?: 45,
                                numberOfSeasons = d.numberOfSeasons ?: 1,
                                numberOfEpisodes = d.numberOfEpisodes ?: 10,
                                genres = d.genres?.joinToString { it.name }.orEmpty(),
                                voteAverage = d.voteAverage ?: (item.voteAverage ?: 0.0),
                                inLibrary = true
                            )
                        }
                    } catch (_: Exception) {
                        MediaEntity(
                            id = item.id,
                            title = item.displayTitle,
                            mediaType = item.effectiveMediaType,
                            posterPath = item.posterPath,
                            backdropPath = item.backdropPath,
                            overview = item.overview.orEmpty(),
                            releaseDate = item.effectiveDate,
                            runtimeMinutes = if (isMovie) 120 else 45,
                            numberOfSeasons = if (isMovie) 0 else 1,
                            numberOfEpisodes = if (isMovie) 0 else 10,
                            genres = "",
                            voteAverage = item.voteAverage ?: 0.0,
                            inLibrary = true
                        )
                    }
                    mediaDao.insertMedia(entity)
                } else if (!entity.inLibrary) {
                    entity = entity.copy(inLibrary = true)
                    mediaDao.updateMedia(entity)
                }

                if (isMovie) {
                    watchDao.insertRecord(
                        WatchRecordEntity(
                            mediaId = entity.id,
                            seasonNumber = 0,
                            episodeNumber = 0,
                            durationMinutes = entity.runtimeMinutes.coerceAtLeast(1),
                            watchedAt = System.currentTimeMillis()
                        )
                    )
                    _statusMessage.value = "Oznaczono film jako obejrzany: ${entity.title} (+${entity.runtimeMinutes} min)"
                } else {
                    val totalSeasons = entity.numberOfSeasons.coerceAtLeast(1)
                    for (seasonNum in 1..totalSeasons) {
                        markSeasonWatchedUseCase.markSeasonAsWatched(
                            mediaId = entity.id,
                            seasonNumber = seasonNum,
                            fallbackDurationMinutes = entity.runtimeMinutes.coerceAtLeast(20)
                        )
                    }
                    _statusMessage.value = "Oznaczono cały serial jako obejrzany: ${entity.title}"
                }

                scheduleAutoSync()
                loadRecommendations()
                loadCalendarUpcoming()
            } catch (_: Exception) {
                _statusMessage.value = "Nie udało się oznaczyć jako obejrzane."
            }
        }
    }

    private fun loadTrending() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val trending = tmdbApi.getTrendingWeekly()
                _trendingItems.value = trending.results
                    .filter { it.mediaType == "movie" || it.mediaType == "tv" }
                    .take(12)
            } catch (_: Exception) {
                // offline
            }
        }
    }

    fun loadRecommendations() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val excluded = syncManager.excludedRecommendationIds.value
                val dislikedGenres = syncManager.dislikedGenreCounts.value
                val recs = recommendationEngine.getRecommendations(
                    extraExcludedIds = excluded,
                    dislikedGenreCounts = dislikedGenres,
                    page = 1
                )
                // Dopisuj nowe pozycje wyłącznie NA KONIEC kolejki, aby nigdy nie podmieniać aktualnej karty na wierzchu!
                _recommendations.update { existing ->
                    val kept = existing.filter { it.id !in excluded }
                    val keptIds = kept.map { it.id }.toSet()
                    val fresh = recs.filter { it.id !in excluded && it.id !in keptIds }
                    (kept + fresh).distinctBy { it.id }
                }
            } catch (_: Exception) {
                // zachowaj obecną kolejkę
            }
            loadViewerTasteProfile()
        }
    }

    /**
     * Dociąga kolejną stronę proponowanych filmów i seriali w tle i dopisuje je wyłącznie na koniec talii,
     * nie zmieniając nigdy karty aktualnie wyświetlanej na wierzchu.
     */
    fun loadMoreDiscoveryCards(preferredMediaType: String? = null) {
        if (_isLoadingMoreDiscovery.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMoreDiscovery.value = true
            try {
                val libraryIds = mediaDao.getLibraryMediaDirect().map { it.id }.toSet()
                val excluded = syncManager.excludedRecommendationIds.value + _dismissedDiscoveryIds.value + libraryIds
                val dislikedGenres = syncManager.dislikedGenreCounts.value
                val existingIds = _recommendations.value.map { it.id }.toMutableSet()
                val collectedFresh = mutableListOf<TmdbSearchResult>()

                fun matchesType(item: TmdbSearchResult): Boolean {
                    return preferredMediaType == null || item.effectiveMediaType == preferredMediaType
                }

                // Spróbuj do 3 kolejnych stron z silnika rekomendacji
                repeat(3) {
                    if (collectedFresh.count(::matchesType) >= 10) return@repeat
                    discoveryPage = (discoveryPage % 100) + 1
                    val pageRecs = recommendationEngine.getRecommendations(
                        extraExcludedIds = excluded + existingIds,
                        dislikedGenreCounts = dislikedGenres,
                        page = discoveryPage
                    )
                    for (item in pageRecs) {
                        if (item.id !in excluded && existingIds.add(item.id)) {
                            collectedFresh.add(item)
                        }
                    }
                }

                // Gwarantowany bezpośredni fallback z TMDB Discover dla wybranego typu (Seriale / Filmy / Oba)
                if (collectedFresh.count(::matchesType) < 8 ||
                    (preferredMediaType == null && (collectedFresh.count { it.effectiveMediaType == "tv" } < 5 || collectedFresh.count { it.effectiveMediaType == "movie" } < 5))
                ) {
                    val directPage = (discoveryPage % 100) + 1
                    discoveryPage = directPage
                    if (preferredMediaType == null || preferredMediaType == "tv") {
                        try {
                            val tvRes = tmdbApi.discoverTvByGenres(genreIds = null, withoutGenres = null, voteCountGte = 100, page = directPage).results
                            for (item in tvRes) {
                                if (!item.posterPath.isNullOrBlank() && item.id !in excluded && existingIds.add(item.id)) {
                                    collectedFresh.add(item.copy(mediaType = "tv"))
                                }
                            }
                        } catch (_: Exception) { }
                    }
                    if (preferredMediaType == null || preferredMediaType == "movie") {
                        try {
                            val movieRes = tmdbApi.discoverMoviesByGenres(genreIds = null, withoutGenres = null, voteCountGte = 100, page = directPage).results
                            for (item in movieRes) {
                                if (!item.posterPath.isNullOrBlank() && item.id !in excluded && existingIds.add(item.id)) {
                                    collectedFresh.add(item.copy(mediaType = "movie"))
                                }
                            }
                        } catch (_: Exception) { }
                    }
                }

                // Przeplataj Seriale i Filmy 1:1 (Serial, Film, Serial, Film...) w nowo dociąganej paczce,
                // aby w trybie „Oba” nigdy nie było długiej serii samych filmów ani samych seriali!
                val tvBatch = collectedFresh.filter { it.effectiveMediaType == "tv" }
                val movieBatch = collectedFresh.filter { it.effectiveMediaType == "movie" }
                val interleavedFresh = mutableListOf<TmdbSearchResult>()
                val maxLen = maxOf(tvBatch.size, movieBatch.size)
                for (i in 0 until maxLen) {
                    if (i < tvBatch.size) interleavedFresh.add(tvBatch[i])
                    if (i < movieBatch.size) interleavedFresh.add(movieBatch[i])
                }

                if (interleavedFresh.isNotEmpty()) {
                    _recommendations.update { existing ->
                        (existing + interleavedFresh).distinctBy { it.id }
                    }
                } else {
                    _statusMessage.value = "Sprawdź połączenie z internetem i spróbuj ponownie."
                }
            } catch (_: Exception) {
                _statusMessage.value = "Brak połączenia z internetem – nie udało się pobrać kolejnych pozycji."
            } finally {
                _isLoadingMoreDiscovery.value = false
            }
        }
    }

    fun selectProfileYear(year: Int?) {
        _selectedProfileYear.value = year
        loadViewerTasteProfile()
    }

    fun loadViewerTasteProfile() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!_viewerTasteProfile.value.hasAnyData) {
                _viewerTasteProfile.update { it.copy(isLoading = true) }
            }
            try {
                _viewerTasteProfile.value = recommendationEngine.buildTasteProfile(
                    selectedYear = _selectedProfileYear.value
                )
            } catch (_: Exception) {
                _viewerTasteProfile.update { it.copy(isLoading = false) }
            }
        }
    }

    fun dismissDiscoveryCard(mediaId: Long) {
        _dismissedDiscoveryIds.update { it + mediaId }
    }

    fun resetDiscoveryDeck() {
        loadMoreDiscoveryCards()
    }

    fun swipeRightAddToLibrary(item: TmdbSearchResult) {
        discoverySwipeHistory.addLast(item to "right")
        _canUndoDiscoverySwipe.value = true
        _dismissedDiscoveryIds.update { it + item.id }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = mediaDao.getMediaByIdDirect(item.id)
                if (existing != null) {
                    if (!existing.inLibrary) {
                        mediaDao.updateMedia(existing.copy(inLibrary = true))
                    }
                } else {
                    val isMovie = item.effectiveMediaType == "movie"
                    val entity = try {
                        if (isMovie) {
                            val d = tmdbApi.getMovieDetails(item.id)
                            MediaEntity(
                                id = d.id,
                                title = d.title,
                                mediaType = "movie",
                                posterPath = d.posterPath ?: item.posterPath,
                                backdropPath = d.backdropPath ?: item.backdropPath,
                                overview = d.overview ?: item.overview.orEmpty(),
                                releaseDate = d.releaseDate ?: item.effectiveDate,
                                runtimeMinutes = d.runtime ?: 120,
                                numberOfSeasons = 0,
                                numberOfEpisodes = 0,
                                genres = d.genres?.joinToString { it.name }.orEmpty(),
                                voteAverage = d.voteAverage ?: (item.voteAverage ?: 0.0),
                                inLibrary = true
                            )
                        } else {
                            val d = tmdbApi.getTvDetails(item.id)
                            MediaEntity(
                                id = d.id,
                                title = d.name,
                                mediaType = "tv",
                                posterPath = d.posterPath ?: item.posterPath,
                                backdropPath = d.backdropPath ?: item.backdropPath,
                                overview = d.overview ?: item.overview.orEmpty(),
                                releaseDate = d.firstAirDate ?: item.effectiveDate,
                                runtimeMinutes = d.episodeRunTime?.firstOrNull() ?: 45,
                                numberOfSeasons = d.numberOfSeasons ?: 1,
                                numberOfEpisodes = d.numberOfEpisodes ?: 10,
                                genres = d.genres?.joinToString { it.name }.orEmpty(),
                                voteAverage = d.voteAverage ?: (item.voteAverage ?: 0.0),
                                inLibrary = true
                            )
                        }
                    } catch (_: Exception) {
                        MediaEntity(
                            id = item.id,
                            title = item.displayTitle,
                            mediaType = item.effectiveMediaType,
                            posterPath = item.posterPath,
                            backdropPath = item.backdropPath,
                            overview = item.overview.orEmpty(),
                            releaseDate = item.effectiveDate,
                            runtimeMinutes = if (isMovie) 120 else 45,
                            numberOfSeasons = if (isMovie) 0 else 1,
                            numberOfEpisodes = if (isMovie) 0 else 10,
                            genres = "",
                            voteAverage = item.voteAverage ?: 0.0,
                            inLibrary = true
                        )
                    }
                    mediaDao.insertMedia(entity)
                }
                _statusMessage.value = "Dodano do biblioteki: ${item.displayTitle}"
                scheduleAutoSync()
                loadCalendarUpcoming()
            } catch (_: Exception) {
                // ignoruj
            }
        }
    }

    fun loadCalendarUpcoming() {
        calendarLoadJob?.cancel()
        calendarLoadJob = viewModelScope.launch(Dispatchers.IO) {
            _isCalendarLoading.value = true
            val appLocale = Locale.getDefault()
            val isoFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val displayFormat = SimpleDateFormat("EEEE, d MMM", appLocale)

            val todayCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val todayMillis = todayCal.timeInMillis

            fun buildGroups(itemsList: List<Pair<String, UpcomingEpisodeCardItem>>): List<UpcomingGroup> {
                if (itemsList.isEmpty()) return emptyList()
                return itemsList
                    .groupBy { it.first }
                    .toSortedMap()
                    .map { (dateIso, items) ->
                        val parsed = try { isoFormat.parse(dateIso) } catch (_: Exception) { null }
                        val diffDays = if (parsed != null) {
                            TimeUnit.MILLISECONDS.toDays(parsed.time - todayMillis)
                        } else 0L
                        val badge = when {
                            diffDays < 0L -> if (appLocale.language == "pl") "wczoraj" else "yesterday"
                            diffDays == 0L -> if (appLocale.language == "pl") "dzisiaj" else "today"
                            diffDays == 1L -> if (appLocale.language == "pl") "jutro" else "tomorrow"
                            else -> if (appLocale.language == "pl") "za $diffDays dni" else "in ${diffDays}d"
                        }
                        val label = if (parsed != null) {
                            displayFormat.format(parsed).replaceFirstChar { it.titlecase(appLocale) }
                        } else dateIso
                        UpcomingGroup(
                            dateLabel = label,
                            badgeLabel = badge,
                            episodes = items.map { it.second }.distinctBy { "${it.mediaId}_${it.episodeCodeAndTitle}" },
                            dateIso = dateIso
                        )
                    }
            }

            val collected = mutableListOf<Pair<String, UpcomingEpisodeCardItem>>()

            try {
                val libraryAll = mediaDao.getLibraryMediaDirect().filter { !it.isPaused }
                val libraryTv = libraryAll.filter { it.mediaType == "tv" }
                val libraryMovies = libraryAll.filter { it.mediaType == "movie" }

                // 1. Natychmiast dodaj nadchodzące filmy z lokalnej bazy (0 ms, bez sieci!)
                for (movie in libraryMovies) {
                    val rel = movie.releaseDate.trim()
                    if (rel.length >= 10) {
                        val parsed = try { isoFormat.parse(rel.take(10)) } catch (_: Exception) { null }
                        if (parsed != null && parsed.time >= todayMillis - TimeUnit.DAYS.toMillis(1)) {
                            val dur = movie.runtimeMinutes.takeIf { it > 0 } ?: 120
                            collected.add(
                                rel.take(10) to UpcomingEpisodeCardItem(
                                    mediaId = movie.id,
                                    showTitle = movie.title,
                                    episodeCodeAndTitle = if (appLocale.language == "pl") "Film • Premiera kinowa / VOD" else "Movie • Cinema / VOD release",
                                    timeBadge = "$dur min",
                                    airTimeHint = "${if (appLocale.language == "pl") "Premiera filmu" else "Movie release"} • ${rel.take(10)}",
                                    stillPath = movie.backdropPath ?: movie.posterPath,
                                    posterPath = movie.posterPath,
                                    airDateIso = rel.take(10),
                                    mediaType = "movie"
                                )
                            )
                        }
                    }
                }
                if (collected.isNotEmpty()) {
                    _calendarGroups.value = buildGroups(collected)
                }

                // 2. Równoległe sprawdzanie seriali w paczkach po 10:
                //    pomijamy getTvSeasonDetails dla zakończonych seriali (gdy nextEpisodeToAir == null)!
                for (chunk in libraryTv.chunked(10)) {
                    val chunkResults = coroutineScope {
                        chunk.map { show ->
                            async {
                                val localIso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                val showItems = mutableListOf<Pair<String, UpcomingEpisodeCardItem>>()
                                try {
                                    val tvDetails = tmdbApi.getTvDetails(show.id)
                                    val nextEp = tvDetails.nextEpisodeToAir ?: return@async showItems
                                    val airTimeHint = estimatePolishAirTimeHint(tvDetails)
                                    val defaultRuntime = tvDetails.episodeRunTime?.firstOrNull { it > 0 }
                                        ?: show.runtimeMinutes.takeIf { it > 0 }
                                        ?: 45

                                    // Pobierz pełny sezon TYLKO dla aktywnie emitowanych seriali (mających nextEpisodeToAir)
                                    val seasonNum = nextEp.seasonNumber.takeIf { it > 0 }
                                        ?: tvDetails.numberOfSeasons
                                        ?: show.numberOfSeasons
                                    val episodesToCheck = if (seasonNum > 0) {
                                        try {
                                            tmdbApi.getTvSeasonDetails(show.id, seasonNum).episodes
                                        } catch (_: Exception) {
                                            listOf(nextEp)
                                        }
                                    } else {
                                        listOf(nextEp)
                                    }

                                    episodesToCheck.forEach { ep ->
                                        val airDate = ep.airDate
                                        if (!airDate.isNullOrBlank()) {
                                            val parsed = try { localIso.parse(airDate) } catch (_: Exception) { null }
                                            if (parsed != null && parsed.time >= todayMillis - TimeUnit.DAYS.toMillis(1)) {
                                                val code = "S${ep.seasonNumber}E${ep.episodeNumber}"
                                                val titleSuffix = if (ep.name.isNotBlank()) " – ${ep.name}" else ""
                                                val epMinutes = ep.runtime?.takeIf { it > 0 } ?: defaultRuntime
                                                showItems.add(
                                                    airDate to UpcomingEpisodeCardItem(
                                                        mediaId = show.id,
                                                        showTitle = show.title,
                                                        episodeCodeAndTitle = "$code$titleSuffix",
                                                        timeBadge = "$epMinutes min",
                                                        airTimeHint = airTimeHint,
                                                        stillPath = ep.stillPath ?: tvDetails.backdropPath,
                                                        posterPath = tvDetails.posterPath ?: show.posterPath,
                                                        airDateIso = airDate
                                                    )
                                                )
                                            }
                                        }
                                    }
                                } catch (_: Exception) {
                                    // ignoruj pojedynczy serial
                                }
                                showItems
                            }
                        }.awaitAll()
                    }
                    val hadNew = chunkResults.any { it.isNotEmpty() }
                    chunkResults.forEach { collected.addAll(it) }
                    // Aktualizuj ekran na bieżąco po każdej paczce, zamiast czekać do końca!
                    if (hadNew) {
                        _calendarGroups.value = buildGroups(collected)
                    }
                }
            } catch (_: Exception) {
                // brak sieci
            } finally {
                _calendarGroups.value = buildGroups(collected)
                _isCalendarLoading.value = false
            }
        }
    }

    /**
     * Szacuje przybliżoną polską godzinę premiery odcinka na podstawie stacji / platformy (TMDB networks)
     * i kraju produkcji (czas polski CET/CEST).
     */
    private fun estimatePolishAirTimeHint(details: TmdbTvDetails): String {
        val network = details.networks?.firstOrNull()
        val netName = network?.name?.trim().orEmpty()
        val netLower = netName.lowercase()
        val countries = (details.originCountry.orEmpty() + listOfNotNull(network?.originCountry))
            .map { it.uppercase(Locale.US) }

        val isPl = Locale.getDefault().language == "pl"
        val prefix = if (isPl) "Premiera ok." else "Airs ~"
        val timeText = when {
            "netflix" in netLower || "disney" in netLower || "prime" in netLower ||
                "amazon" in netLower || "apple tv" in netLower || "hulu" in netLower ||
                "paramount" in netLower || "skyshowtime" in netLower || "peacock" in netLower ->
                "$prefix 09:00"
            "hbo" in netLower || netLower == "max" || "max " in netLower ->
                "$prefix 03:00"
            "fox" in netLower || "cbs" in netLower || "nbc" in netLower || "abc" in netLower ||
                "the cw" in netLower || "amc" in netLower || "fx" == netLower ||
                "showtime" in netLower || "adult swim" in netLower || "comedy central" in netLower ||
                "syfy" in netLower || "starz" in netLower ->
                "$prefix 02:00–03:00"
            "bbc" in netLower || "itv" in netLower || "channel 4" in netLower || "sky" in netLower ->
                "$prefix 22:00"
            "tvp" in netLower || "tvn" in netLower || "polsat" in netLower ||
                "canal+" in netLower || "player" in netLower || "PL" in countries ->
                "$prefix 20:00–21:00"
            "crunchyroll" in netLower || "JP" in countries ->
                "$prefix 17:00"
            "US" in countries ->
                "$prefix 03:00–09:00"
            else ->
                "$prefix 09:00"
        }

        return if (netName.isNotBlank()) "$timeText • $netName" else timeText
    }

    /**
     * Otwiera szczegóły danego filmu lub serialu
     */
    fun selectMedia(mediaId: Long, mediaType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _selectedMediaState.update { it.copy(isLoading = true, error = null) }
            try {
                // Zawsze respektuj kliknięty typ (movie vs tv), ponieważ na TMDB film i serial mogą mieć to samo ID!
                val requestedType = if (mediaType == "movie") "movie" else "tv"
                val isMovie = requestedType == "movie"
                val existingAnyType = mediaDao.getMediaByIdDirect(mediaId)
                var local = existingAnyType?.takeIf { it.mediaType == requestedType }

                if (local == null) {
                    if (isMovie) {
                        val tmdbMovie = tmdbApi.getMovieDetails(mediaId)
                        local = MediaEntity(
                            id = tmdbMovie.id,
                            title = tmdbMovie.title,
                            mediaType = "movie",
                            posterPath = tmdbMovie.posterPath,
                            backdropPath = tmdbMovie.backdropPath,
                            overview = tmdbMovie.overview ?: "",
                            releaseDate = tmdbMovie.releaseDate ?: "",
                            runtimeMinutes = tmdbMovie.runtime ?: 120,
                            numberOfSeasons = 0,
                            numberOfEpisodes = 0,
                            genres = tmdbMovie.genres?.joinToString { it.name } ?: "",
                            voteAverage = tmdbMovie.voteAverage ?: 0.0,
                            inLibrary = false
                        )
                    } else {
                        val tmdbTv = tmdbApi.getTvDetails(mediaId)
                        local = MediaEntity(
                            id = tmdbTv.id,
                            title = tmdbTv.name,
                            mediaType = "tv",
                            posterPath = tmdbTv.posterPath,
                            backdropPath = tmdbTv.backdropPath,
                            overview = tmdbTv.overview ?: "",
                            releaseDate = tmdbTv.firstAirDate ?: "",
                            runtimeMinutes = tmdbTv.episodeRunTime?.firstOrNull() ?: 45,
                            numberOfSeasons = tmdbTv.numberOfSeasons ?: 1,
                            numberOfEpisodes = tmdbTv.numberOfEpisodes ?: 10,
                            genres = tmdbTv.genres?.joinToString { it.name } ?: "",
                            voteAverage = tmdbTv.voteAverage ?: 0.0,
                            inLibrary = false
                        )
                    }
                    // Zapisz w Room tylko jeśli nie koliduje z inną zapisaną pozycją w bibliotece
                    if (existingAnyType == null) {
                        mediaDao.insertMedia(local)
                    } else if (!existingAnyType.inLibrary) {
                        mediaDao.updateMedia(local)
                    }
                }

                val records = watchDao.getRecordsForMediaDirect(mediaId)
                val maxSeasons = local.numberOfSeasons.coerceAtLeast(1)

                var targetSeason = if (!isMovie) {
                    val furthest = records
                        .filter { it.seasonNumber > 0 }
                        .maxWithOrNull(compareBy<WatchRecordEntity> { it.seasonNumber }.thenBy { it.episodeNumber })
                    (furthest?.seasonNumber ?: 1).coerceIn(1, maxSeasons)
                } else 1

                var episodes = emptyList<TmdbEpisodeSummary>()
                var watchedEpisodes = emptySet<Int>()
                var isSeasonFullyWatched = false

                // Pobieraj listę odcinków i komentarze równolegle
                val (initialEpisodes, comments) = coroutineScope {
                    val epDef = async {
                        if (!isMovie) loadSeasonEpisodesOrFallback(local, targetSeason) else emptyList()
                    }
                    val comDef = async { fetchCombinedComments(mediaId, isMovie) }
                    epDef.await() to comDef.await()
                }

                if (!isMovie) {
                    episodes = initialEpisodes
                    watchedEpisodes = records.filter { it.seasonNumber == targetSeason }.map { it.episodeNumber }.toSet()
                    isSeasonFullyWatched = episodes.isNotEmpty() && watchedEpisodes.containsAll(episodes.map { it.episodeNumber })

                    // Jeśli bieżący sezon jest w całości obejrzany, przejdź automatycznie do kolejnego dostępnego sezonu
                    if (isSeasonFullyWatched && targetSeason < maxSeasons) {
                        targetSeason += 1
                        episodes = loadSeasonEpisodesOrFallback(local, targetSeason)
                        watchedEpisodes = records.filter { it.seasonNumber == targetSeason }.map { it.episodeNumber }.toSet()
                        isSeasonFullyWatched = episodes.isNotEmpty() && watchedEpisodes.containsAll(episodes.map { it.episodeNumber })
                    }
                }
                val localRatings = comments.filter { !it.isFromTmdb && it.rating != null }.mapNotNull { it.rating }
                val avgRating = if (localRatings.isNotEmpty()) localRatings.average() else null
                val movieWatchCount = records.count { it.seasonNumber == 0 && it.episodeNumber == 0 }
                val isMovieWatched = movieWatchCount > 0
                val seasonRewatchCount = computeSeasonRewatchCount(
                    records.filter { it.seasonNumber == targetSeason },
                    episodes
                )
                val seriesWatchCount = if (!isMovie && local.numberOfEpisodes > 0) {
                    records.count { it.seasonNumber > 0 } / local.numberOfEpisodes
                } else 0

                _selectedMediaState.value = SelectedMediaUiState(
                    mediaEntity = local,
                    isMovie = isMovie,
                    selectedSeasonNumber = targetSeason,
                    seasonEpisodes = episodes,
                    watchedEpisodeNumbers = watchedEpisodes,
                    isSeasonFullyWatched = isSeasonFullyWatched,
                    seasonRewatchCount = seasonRewatchCount,
                    seriesWatchCount = seriesWatchCount,
                    isMovieWatched = isMovieWatched,
                    movieWatchCount = movieWatchCount,
                    comments = comments,
                    userAverageRating = avgRating,
                    userRatingsCount = localRatings.size,
                    watchProviders = null,
                    isProvidersLoading = true,
                    isLoading = false,
                    isSeasonLoading = false
                )
                loadWatchProvidersAsync(mediaId, isMovie)
                if (isMovie) {
                    loadMovieCollectionAsync(mediaId)
                }
            } catch (e: Exception) {
                _selectedMediaState.update { it.copy(isLoading = false, error = e.localizedMessage) }
            }
        }
    }

    private fun loadWatchProvidersAsync(mediaId: Long, isMovie: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val response = if (isMovie) {
                    tmdbApi.getMovieWatchProviders(mediaId)
                } else {
                    tmdbApi.getTvWatchProviders(mediaId)
                }
                val deviceCountry = Locale.getDefault().country.uppercase(Locale.US)
                val preferredOrder = listOf(deviceCountry, "PL", "US")
                    .filter { it.length == 2 }
                    .distinct()

                var pickedCode = "PL"
                var pickedCountry: TmdbCountryWatchProviders? = null
                for (code in preferredOrder) {
                    val candidate = response.results[code]
                    if (candidate != null && (
                            !candidate.flatrate.isNullOrEmpty() ||
                                !candidate.free.isNullOrEmpty() ||
                                !candidate.ads.isNullOrEmpty() ||
                                !candidate.rent.isNullOrEmpty() ||
                                !candidate.buy.isNullOrEmpty()
                            )
                    ) {
                        pickedCode = code
                        pickedCountry = candidate
                        break
                    }
                }
                if (pickedCountry == null) {
                    pickedCountry = response.results["PL"] ?: response.results["US"]
                    pickedCode = if (response.results.containsKey("PL")) "PL" else "US"
                }

                val subscription = pickedCountry?.flatrate.orEmpty()
                    .sortedBy { it.displayPriority }
                    .distinctBy { it.providerId }
                    .map { WatchProviderItem(it.providerId, it.providerName, it.logoPath) }

                val free = (pickedCountry?.free.orEmpty() + pickedCountry?.ads.orEmpty())
                    .sortedBy { it.displayPriority }
                    .distinctBy { it.providerId }
                    .filter { f -> subscription.none { it.id == f.providerId } }
                    .map { WatchProviderItem(it.providerId, it.providerName, it.logoPath) }

                val rentOrBuy = (pickedCountry?.rent.orEmpty() + pickedCountry?.buy.orEmpty())
                    .sortedBy { it.displayPriority }
                    .distinctBy { it.providerId }
                    .filter { r -> subscription.none { it.id == r.providerId } && free.none { it.id == r.providerId } }
                    .map { WatchProviderItem(it.providerId, it.providerName, it.logoPath) }

                val info = WatchProvidersInfo(
                    regionCode = pickedCode,
                    watchLink = pickedCountry?.link,
                    subscription = subscription,
                    free = free,
                    rentOrBuy = rentOrBuy
                )

                _selectedMediaState.update { current ->
                    if (current.mediaEntity?.id == mediaId) {
                        current.copy(watchProviders = info, isProvidersLoading = false)
                    } else current
                }
            } catch (_: Exception) {
                _selectedMediaState.update { current ->
                    if (current.mediaEntity?.id == mediaId) {
                        current.copy(watchProviders = WatchProvidersInfo(), isProvidersLoading = false)
                    } else current
                }
            }
        }
    }

    private fun loadMovieCollectionAsync(movieId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val details = tmdbApi.getMovieDetails(movieId)
                val collection = details.belongsToCollection ?: return@launch
                val colDetails = tmdbApi.getMovieCollection(collection.id)
                val otherParts = colDetails.parts
                    .filter { it.id != movieId && !it.posterPath.isNullOrBlank() }
                    .sortedBy { it.releaseDate?.takeIf { d -> d.isNotBlank() } ?: "9999-99-99" }
                    .map { it.copy(mediaType = "movie") }

                if (otherParts.isNotEmpty()) {
                    _selectedMediaState.update { current ->
                        if (current.mediaEntity?.id == movieId && current.isMovie) {
                            current.copy(
                                collectionName = colDetails.name.ifBlank { collection.name },
                                collectionParts = otherParts
                            )
                        } else current
                    }
                }
            } catch (_: Exception) {
                // brak kolekcji lub offline
            }
        }
    }

    fun toggleInLibrary() {
        val media = _selectedMediaState.value.mediaEntity ?: return
        val newState = !media.inLibrary
        viewModelScope.launch(Dispatchers.IO) {
            mediaDao.setInLibrary(media.id, newState)
            val updated = media.copy(inLibrary = newState)
            _selectedMediaState.update { it.copy(mediaEntity = updated) }
            loadCalendarUpcoming()
            scheduleAutoSync()
        }
    }

    private suspend fun loadSeasonEpisodesOrFallback(
        media: MediaEntity,
        seasonNumber: Int
    ): List<TmdbEpisodeSummary> {
        return try {
            tmdbApi.getTvSeasonDetails(media.id, seasonNumber).episodes
        } catch (_: Exception) {
            (1..10).map { epNum ->
                TmdbEpisodeSummary(
                    id = epNum.toLong(),
                    name = "Odcinek $epNum",
                    episodeNumber = epNum,
                    seasonNumber = seasonNumber,
                    runtime = media.runtimeMinutes,
                    airDate = null,
                    overview = null,
                    stillPath = null,
                    voteAverage = null
                )
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (current.isMovie || current.selectedSeasonNumber == seasonNumber) return

        viewModelScope.launch(Dispatchers.IO) {
            _selectedMediaState.update {
                it.copy(
                    selectedSeasonNumber = seasonNumber,
                    isSeasonLoading = true
                )
            }
            val episodes = loadSeasonEpisodesOrFallback(media, seasonNumber)
            val records = watchDao.getRecordsForSeasonDirect(media.id, seasonNumber)
            val watchedEpisodes = records.map { it.episodeNumber }.toSet()
            val isFullyWatched = episodes.isNotEmpty() && watchedEpisodes.containsAll(episodes.map { it.episodeNumber })
            val seasonRewatchCount = computeSeasonRewatchCount(records, episodes)

            _selectedMediaState.update {
                it.copy(
                    selectedSeasonNumber = seasonNumber,
                    seasonEpisodes = episodes,
                    watchedEpisodeNumbers = watchedEpisodes,
                    isSeasonFullyWatched = isFullyWatched,
                    seasonRewatchCount = seasonRewatchCount,
                    isSeasonLoading = false
                )
            }
        }
    }

    private fun computeSeasonRewatchCount(
        seasonRecords: List<WatchRecordEntity>,
        episodes: List<TmdbEpisodeSummary>
    ): Int {
        if (episodes.isEmpty() || seasonRecords.isEmpty()) return 0
        val countsByEp = seasonRecords.groupingBy { it.episodeNumber }.eachCount()
        return episodes.minOfOrNull { ep -> countsByEp[ep.episodeNumber] ?: 0 } ?: 0
    }

    private fun isUnreleasedDate(dateIso: String?): Boolean {
        val cleaned = dateIso?.trim().orEmpty()
        if (cleaned.length < 10) return false
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return cleaned.take(10) > todayIso
    }

    fun toggleEpisode(episode: TmdbEpisodeSummary) {
        toggleEpisodeWatched(episode.episodeNumber)
    }

    fun toggleEpisodeWatched(episodeNumber: Int) {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        val season = current.selectedSeasonNumber

        viewModelScope.launch(Dispatchers.IO) {
            val isWatched = current.watchedEpisodeNumbers.contains(episodeNumber)
            val ep = current.seasonEpisodes.find { it.episodeNumber == episodeNumber }
            if (!isWatched && isUnreleasedDate(ep?.airDate)) {
                _statusMessage.value = "Ten odcinek nie miał jeszcze premiery (${ep?.airDate})."
                return@launch
            }
            if (isWatched) {
                watchDao.deleteRecord(media.id, season, episodeNumber)
            } else {
                if (!media.inLibrary) {
                    mediaDao.setInLibrary(media.id, true)
                }
                val duration = ep?.runtime?.takeIf { it > 0 } ?: media.runtimeMinutes
                watchDao.insertRecord(
                    WatchRecordEntity(
                        mediaId = media.id,
                        seasonNumber = season,
                        episodeNumber = episodeNumber,
                        episodeTitle = ep?.name ?: "Odcinek $episodeNumber",
                        watchedAt = System.currentTimeMillis(),
                        durationMinutes = duration
                    )
                )
            }

            val updatedRecords = watchDao.getRecordsForSeasonDirect(media.id, season)
            val updatedWatched = updatedRecords.map { it.episodeNumber }.toSet()
            val isFullyWatched = current.seasonEpisodes.isNotEmpty() && updatedWatched.containsAll(current.seasonEpisodes.map { it.episodeNumber })

            val updatedMedia = if (!isWatched && !media.inLibrary) media.copy(inLibrary = true) else media
            _selectedMediaState.update {
                it.copy(
                    mediaEntity = updatedMedia,
                    watchedEpisodeNumbers = updatedWatched,
                    isSeasonFullyWatched = isFullyWatched
                )
            }
            scheduleAutoSync()

            // Jeśli właśnie ukończono cały sezon, automatycznie przenieś na następny sezon
            if (!isWatched && isFullyWatched && season < updatedMedia.numberOfSeasons) {
                val nextSeason = season + 1
                _statusMessage.value = "Ukończono Sezon $season! Przeniesiono na Sezon $nextSeason."
                selectSeason(nextSeason)
            }
        }
    }

    fun toggleWholeSeasonWatched() {
        val current = _selectedMediaState.value
        markCurrentSeasonWatched(!current.isSeasonFullyWatched)
    }

    fun markCurrentSeasonWatched(watched: Boolean) {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (current.isMovie) return
        val season = current.selectedSeasonNumber

        viewModelScope.launch(Dispatchers.IO) {
            if (watched) {
                if (!media.inLibrary) {
                    mediaDao.setInLibrary(media.id, true)
                }
                markSeasonWatchedUseCase.markSeasonAsWatched(
                    mediaId = media.id,
                    seasonNumber = season,
                    fallbackEpisodeCount = current.seasonEpisodes.size.coerceAtLeast(10),
                    fallbackDurationMinutes = media.runtimeMinutes
                )
            } else {
                markSeasonWatchedUseCase.unmarkSeason(
                    mediaId = media.id,
                    seasonNumber = season
                )
            }

            val updatedRecords = watchDao.getRecordsForSeasonDirect(media.id, season)
            val updatedWatched = updatedRecords.map { it.episodeNumber }.toSet()
            val updatedMedia = if (watched && !media.inLibrary) media.copy(inLibrary = true) else media
            val rewatchCount = computeSeasonRewatchCount(updatedRecords, current.seasonEpisodes)

            _selectedMediaState.update {
                it.copy(
                    mediaEntity = updatedMedia,
                    watchedEpisodeNumbers = updatedWatched,
                    isSeasonFullyWatched = watched,
                    seasonRewatchCount = rewatchCount
                )
            }
            scheduleAutoSync()

            // Automatyczne przejście na następny sezon po oznaczeniu całego sezonu jako obejrzanego
            if (watched && season < updatedMedia.numberOfSeasons) {
                val nextSeason = season + 1
                _statusMessage.value = "Sezon $season obejrzany! Przeniesiono na Sezon $nextSeason."
                selectSeason(nextSeason)
            }
        }
    }

    /**
     * Dodaje ponowne obejrzenie (rewatch) całego bieżącego sezonu — bez kasowania poprzednich seansów.
     */
    fun rewatchCurrentSeason() {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (current.isMovie) return
        val season = current.selectedSeasonNumber

        viewModelScope.launch(Dispatchers.IO) {
            if (!media.inLibrary) {
                mediaDao.setInLibrary(media.id, true)
            }
            markSeasonWatchedUseCase.markSeasonAsWatched(
                mediaId = media.id,
                seasonNumber = season,
                fallbackEpisodeCount = current.seasonEpisodes.size.coerceAtLeast(10),
                fallbackDurationMinutes = media.runtimeMinutes
            )

            val updatedRecords = watchDao.getRecordsForSeasonDirect(media.id, season)
            val updatedWatched = updatedRecords.map { it.episodeNumber }.toSet()
            val rewatchCount = computeSeasonRewatchCount(updatedRecords, current.seasonEpisodes)

            _selectedMediaState.update {
                it.copy(
                    mediaEntity = if (!media.inLibrary) media.copy(inLibrary = true) else media,
                    watchedEpisodeNumbers = updatedWatched,
                    isSeasonFullyWatched = true,
                    seasonRewatchCount = rewatchCount
                )
            }
            _statusMessage.value = "Dodano ponowne obejrzenie Sezonu $season (${rewatchCount}×)!"
            scheduleAutoSync()
        }
    }

    /**
     * Oznacza cały serial (wszystkie sezony i odcinki) jako obejrzany.
     * Można kliknąć wielokrotnie – każde kliknięcie dolicza kolejne pełne obejrzenie serialu (1×, 2×, 3×...).
     */
    fun markWholeSeriesWatched() {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (current.isMovie || current.isMarkingWholeSeries) return

        viewModelScope.launch(Dispatchers.IO) {
            _selectedMediaState.update { it.copy(isMarkingWholeSeries = true) }
            try {
                if (!media.inLibrary) {
                    mediaDao.setInLibrary(media.id, true)
                }

                val now = System.currentTimeMillis()
                val defaultDur = media.runtimeMinutes.coerceAtLeast(1)
                val recordsToInsert = mutableListOf<WatchRecordEntity>()

                // Pobierz dokładną liczbę odcinków dla każdego sezonu jednym zapytaniem TMDB
                val seasonsSummary = try {
                    tmdbApi.getTvDetails(media.id).seasons
                        ?.filter { it.seasonNumber > 0 && it.episodeCount > 0 }
                        .orEmpty()
                } catch (_: Exception) {
                    emptyList()
                }

                if (seasonsSummary.isNotEmpty()) {
                    var offset = 0L
                    for (seasonInfo in seasonsSummary) {
                        for (epNum in 1..seasonInfo.episodeCount) {
                            recordsToInsert.add(
                                WatchRecordEntity(
                                    mediaId = media.id,
                                    seasonNumber = seasonInfo.seasonNumber,
                                    episodeNumber = epNum,
                                    episodeTitle = "S${seasonInfo.seasonNumber}E$epNum",
                                    watchedAt = now + offset,
                                    durationMinutes = defaultDur
                                )
                            )
                            offset += 1L
                        }
                    }
                } else {
                    val totalSeasons = media.numberOfSeasons.coerceAtLeast(1)
                    val totalEps = media.numberOfEpisodes.coerceAtLeast(totalSeasons)
                    val basePerSeason = (totalEps / totalSeasons).coerceAtLeast(1)
                    var remaining = totalEps
                    var offset = 0L
                    for (s in 1..totalSeasons) {
                        val count = if (s == totalSeasons) remaining.coerceAtLeast(1) else basePerSeason
                        remaining -= count
                        for (epNum in 1..count) {
                            recordsToInsert.add(
                                WatchRecordEntity(
                                    mediaId = media.id,
                                    seasonNumber = s,
                                    episodeNumber = epNum,
                                    episodeTitle = "S${s}E$epNum",
                                    watchedAt = now + offset,
                                    durationMinutes = defaultDur
                                )
                            )
                            offset += 1L
                        }
                    }
                }

                watchDao.insertRecords(recordsToInsert)

                val allMediaRecords = watchDao.getRecordsForMediaDirect(media.id)
                val totalEpsForCount = recordsToInsert.size.coerceAtLeast(media.numberOfEpisodes.coerceAtLeast(1))
                val newSeriesCount = allMediaRecords.count { it.seasonNumber > 0 } / totalEpsForCount

                val currentSeasonRecords = allMediaRecords.filter { it.seasonNumber == current.selectedSeasonNumber }
                val updatedWatched = currentSeasonRecords.map { it.episodeNumber }.toSet()
                val seasonRewatchCount = computeSeasonRewatchCount(currentSeasonRecords, current.seasonEpisodes)
                val addedMinutes = recordsToInsert.sumOf { it.durationMinutes }

                _selectedMediaState.update {
                    it.copy(
                        mediaEntity = if (!media.inLibrary) media.copy(inLibrary = true) else media,
                        watchedEpisodeNumbers = updatedWatched,
                        isSeasonFullyWatched = true,
                        seasonRewatchCount = seasonRewatchCount,
                        seriesWatchCount = newSeriesCount,
                        isMarkingWholeSeries = false
                    )
                }
                _statusMessage.value = "Obejrzano cały serial (${newSeriesCount}×, +$addedMinutes min)!"
                scheduleAutoSync()
            } catch (e: Exception) {
                _selectedMediaState.update { it.copy(isMarkingWholeSeries = false) }
                _statusMessage.value = "Nie udało się oznaczyć całego serialu: ${e.localizedMessage ?: "błąd"}"
            }
        }
    }

    fun toggleMovieWatched() {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (!current.isMovie) return

        viewModelScope.launch(Dispatchers.IO) {
            val currentlyWatched = current.isMovieWatched
            if (!currentlyWatched && isUnreleasedDate(media.releaseDate)) {
                _statusMessage.value = "Ten film ma premierę dopiero ${media.releaseDate} – nie można go jeszcze oznaczyć jako obejrzany."
                return@launch
            }
            if (currentlyWatched) {
                watchDao.deleteRecord(media.id, 0, 0)
            } else {
                if (!media.inLibrary) {
                    mediaDao.setInLibrary(media.id, true)
                }
                watchDao.insertRecord(
                    WatchRecordEntity(
                        mediaId = media.id,
                        seasonNumber = 0,
                        episodeNumber = 0,
                        episodeTitle = media.title,
                        watchedAt = System.currentTimeMillis(),
                        durationMinutes = media.runtimeMinutes
                    )
                )
            }

            val updatedCount = watchDao.getRecordsForMediaDirect(media.id)
                .count { it.seasonNumber == 0 && it.episodeNumber == 0 }

            _selectedMediaState.update {
                it.copy(
                    mediaEntity = if (!currentlyWatched && !media.inLibrary) media.copy(inLibrary = true) else media,
                    isMovieWatched = updatedCount > 0,
                    movieWatchCount = updatedCount
                )
            }
            scheduleAutoSync()
        }
    }

    /**
     * Dodaje kolejne obejrzenie (rewatch) filmu — dolicza pełny czas trwania do statystyk.
     */
    fun rewatchMovie() {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (!current.isMovie) return
        if (isUnreleasedDate(media.releaseDate)) {
            _statusMessage.value = "Ten film nie miał jeszcze premiery (${media.releaseDate})."
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (!media.inLibrary) {
                mediaDao.setInLibrary(media.id, true)
            }
            watchDao.insertRecord(
                WatchRecordEntity(
                    mediaId = media.id,
                    seasonNumber = 0,
                    episodeNumber = 0,
                    episodeTitle = media.title,
                    watchedAt = System.currentTimeMillis(),
                    durationMinutes = media.runtimeMinutes
                )
            )
            val updatedCount = watchDao.getRecordsForMediaDirect(media.id)
                .count { it.seasonNumber == 0 && it.episodeNumber == 0 }

            _selectedMediaState.update {
                it.copy(
                    mediaEntity = if (!media.inLibrary) media.copy(inLibrary = true) else media,
                    isMovieWatched = true,
                    movieWatchCount = updatedCount
                )
            }
            _statusMessage.value = "Dodano kolejne obejrzenie filmu (${updatedCount}×, +${media.runtimeMinutes} min)!"
            scheduleAutoSync()
        }
    }

    /**
     * Szybkie oznaczenie filmu jako obejrzanego bezpośrednio z listy „Moje Filmy -> W trakcie” na ekranie głównym.
     */
    fun quickMarkMovieWatchedFromHome(media: MediaEntity) {
        if (media.mediaType != "movie") return
        if (isUnreleasedDate(media.releaseDate)) {
            _statusMessage.value = "Ten film ma premierę dopiero ${media.releaseDate} – jeszcze nie wyszedł."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            watchDao.insertRecord(
                WatchRecordEntity(
                    mediaId = media.id,
                    seasonNumber = 0,
                    episodeNumber = 0,
                    episodeTitle = media.title,
                    watchedAt = System.currentTimeMillis(),
                    durationMinutes = media.runtimeMinutes.coerceAtLeast(1)
                )
            )
            _statusMessage.value = "Oznaczono film jako obejrzany: ${media.title} (+${media.runtimeMinutes} min)"
            scheduleAutoSync()
        }
    }

    /**
     * Szybkie oznaczenie kolejnego odcinka serialu jako obejrzanego bezpośrednio z ekranu Głównego (ikona ✓).
     * Jeśli bieżący sezon się skończył, automatycznie przechodzi do S(n+1)E1.
     */
    fun quickMarkNextEpisodeWatchedFromHome(item: MediaProgressItem) {
        val media = item.media
        if (media.mediaType != "tv") {
            quickMarkMovieWatchedFromHome(media)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var targetSeason = item.nextSeasonNumber.coerceAtLeast(1)
                var targetEpisode = item.nextEpisodeNumber.coerceAtLeast(1)
                val maxSeasons = media.numberOfSeasons.coerceAtLeast(1)

                var episodeSummary: TmdbEpisodeSummary? = null
                try {
                    val seasonEps = tmdbApi.getTvSeasonDetails(media.id, targetSeason).episodes
                    episodeSummary = seasonEps.firstOrNull { it.episodeNumber == targetEpisode }
                    if (episodeSummary == null && targetSeason < maxSeasons) {
                        targetSeason += 1
                        targetEpisode = 1
                        val nextSeasonEps = tmdbApi.getTvSeasonDetails(media.id, targetSeason).episodes
                        episodeSummary = nextSeasonEps.firstOrNull { it.episodeNumber == 1 }
                    }
                } catch (_: Exception) {
                    // offline fallback
                }

                if (isUnreleasedDate(episodeSummary?.airDate)) {
                    _statusMessage.value = "S${targetSeason}E${targetEpisode} nie miał jeszcze premiery (${episodeSummary?.airDate})."
                    return@launch
                }

                val duration = episodeSummary?.runtime?.takeIf { it > 0 }
                    ?: media.runtimeMinutes.takeIf { it > 0 }
                    ?: 45
                val epTitle = episodeSummary?.name?.takeIf { it.isNotBlank() } ?: "Odcinek $targetEpisode"

                watchDao.insertRecord(
                    WatchRecordEntity(
                        mediaId = media.id,
                        seasonNumber = targetSeason,
                        episodeNumber = targetEpisode,
                        episodeTitle = epTitle,
                        watchedAt = System.currentTimeMillis(),
                        durationMinutes = duration
                    )
                )
                _statusMessage.value = "Obejrzano: ${media.title} S${targetSeason}E${targetEpisode} (+$duration min)"
                scheduleAutoSync()
            } catch (_: Exception) {
                _statusMessage.value = "Nie udało się zapisać odcinka."
            }
        }
    }

    fun openEpisodeDetails(episode: TmdbEpisodeSummary) {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        val seasonNum = current.selectedSeasonNumber

        _episodeDetailsState.value = EpisodeDetailsUiState(
            isVisible = true,
            isLoading = true,
            mediaId = media.id,
            showTitle = media.title,
            seasonNumber = seasonNum,
            episodeNumber = episode.episodeNumber,
            episodeTitle = episode.name,
            overview = episode.overview ?: "",
            airDate = episode.airDate ?: "",
            runtimeMinutes = episode.runtime ?: media.runtimeMinutes,
            voteAverage = episode.voteAverage ?: 0.0,
            stillPath = episode.stillPath ?: media.backdropPath
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val epDetails = try {
                    tmdbApi.getEpisodeDetails(media.id, seasonNum, episode.episodeNumber, "pl-PL")
                } catch (_: Exception) {
                    null
                }

                // Jeśli polski opis jest pusty, pobierz angielski opis z TMDB
                val finalOverview = if (!epDetails?.overview.isNullOrBlank()) {
                    epDetails!!.overview!!
                } else {
                    try {
                        tmdbApi.getEpisodeDetails(media.id, seasonNum, episode.episodeNumber, "en-US").overview
                            ?.takeIf { it.isNotBlank() }
                            ?: episode.overview.orEmpty()
                    } catch (_: Exception) {
                        episode.overview.orEmpty()
                    }
                }

                val tvCredits = try {
                    tmdbApi.getTvCredits(media.id)
                } catch (_: Exception) {
                    null
                }

                val epCast = epDetails?.credits?.cast.orEmpty()
                val epGuests = epDetails?.credits?.guestStars.orEmpty()
                val tvCast = tvCredits?.cast.orEmpty()

                val combinedCast = buildList {
                    val seen = mutableSetOf<String>()
                    epGuests.forEach { person ->
                        if (seen.add(person.name)) {
                            add(
                                EpisodePersonItem(
                                    name = person.name,
                                    role = person.character?.takeIf { it.isNotBlank() } ?: "Występ gościnny",
                                    profilePath = person.profilePath,
                                    isGuest = true
                                )
                            )
                        }
                    }
                    (epCast + tvCast).forEach { person ->
                        if (seen.add(person.name)) {
                            add(
                                EpisodePersonItem(
                                    name = person.name,
                                    role = person.character?.takeIf { it.isNotBlank() } ?: "Obsada",
                                    profilePath = person.profilePath,
                                    isGuest = false
                                )
                            )
                        }
                    }
                }.take(18)

                val epCrew = epDetails?.credits?.crew.orEmpty()
                val tvCrew = tvCredits?.crew.orEmpty()

                val directors = epCrew
                    .filter { it.job.equals("Director", ignoreCase = true) }
                    .map { it.name }
                    .distinct()

                val writers = epCrew
                    .filter {
                        it.department.equals("Writing", ignoreCase = true) ||
                            it.job.equals("Writer", ignoreCase = true) ||
                            it.job.equals("Screenplay", ignoreCase = true) ||
                            it.job.equals("Story", ignoreCase = true)
                    }
                    .map { it.name }
                    .distinct()

                val musicAndSound = (epCrew + tvCrew)
                    .filter { member ->
                        val dept = member.department.orEmpty()
                        val job = member.job.orEmpty()
                        dept.equals("Sound", ignoreCase = true) ||
                            job.contains("Music", ignoreCase = true) ||
                            job.contains("Composer", ignoreCase = true) ||
                            job.contains("Theme", ignoreCase = true) ||
                            job.contains("Soundtrack", ignoreCase = true)
                    }
                    .distinctBy { "${it.name}_${it.job}" }
                    .map { it.name to translateCrewJob(it.job) }
                    .take(8)

                val epComments = fetchEpisodeComments(media.id, seasonNum, episode.episodeNumber)

                _episodeDetailsState.update {
                    it.copy(
                        isLoading = false,
                        episodeTitle = epDetails?.name?.takeIf { n -> n.isNotBlank() } ?: episode.name,
                        overview = finalOverview,
                        airDate = epDetails?.airDate ?: episode.airDate ?: "",
                        runtimeMinutes = epDetails?.runtime ?: episode.runtime ?: media.runtimeMinutes,
                        voteAverage = epDetails?.voteAverage ?: episode.voteAverage ?: 0.0,
                        stillPath = epDetails?.stillPath ?: episode.stillPath ?: media.backdropPath,
                        cast = combinedCast,
                        directors = directors,
                        writers = writers,
                        musicAndSound = musicAndSound,
                        comments = epComments
                    )
                }
            } catch (_: Exception) {
                val epComments = fetchEpisodeComments(media.id, seasonNum, episode.episodeNumber)
                _episodeDetailsState.update {
                    it.copy(isLoading = false, comments = epComments)
                }
            }
        }
    }

    private fun translateCrewJob(job: String?): String {
        val j = job.orEmpty()
        return when {
            j.contains("Main Title Theme", ignoreCase = true) -> "Motyw główny / Muzyka"
            j.contains("Original Music Composer", ignoreCase = true) -> "Kompozytor muzyki"
            j.contains("Music Supervisor", ignoreCase = true) -> "Kierownictwo muzyczne"
            j.contains("Music Editor", ignoreCase = true) -> "Montaż muzyki"
            j.contains("Music", ignoreCase = true) || j.contains("Composer", ignoreCase = true) -> "Muzyka ($j)"
            j.contains("Sound", ignoreCase = true) -> "Dźwięk ($j)"
            j.isNotBlank() -> j
            else -> "Muzyka i dźwięk"
        }
    }

    fun closeEpisodeDetails() {
        _episodeDetailsState.update { it.copy(isVisible = false) }
    }

    fun addEpisodeComment(content: String, rating: Int, authorName: String) {
        val epState = _episodeDetailsState.value
        if (epState.mediaId == 0L || content.isBlank()) return

        val finalAuthor = authorName.trim().ifBlank { syncManager.userNickname.value }
        val cleanContent = content.trim()
        val safeRating = rating.coerceIn(1, 10)
        syncManager.setUserNickname(finalAuthor)

        viewModelScope.launch(Dispatchers.IO) {
            // Publikacja w zewnętrznej bazie Supabase (jeśli skonfigurowana)
            var publishedRemotely = false
            try {
                SupabaseClient.apiService?.insertComment(
                    SupabaseInsertCommentRequest(
                        mediaId = epState.mediaId,
                        seasonNumber = epState.seasonNumber,
                        episodeNumber = epState.episodeNumber,
                        author = finalAuthor,
                        content = cleanContent,
                        rating = safeRating
                    )
                )
                publishedRemotely = SupabaseClient.isConfigured
            } catch (_: Exception) {
                // brak sieci – zapisz lokalnie
            }

            commentDao.insertComment(
                CommentEntity(
                    mediaId = epState.mediaId,
                    seasonNumber = epState.seasonNumber,
                    episodeNumber = epState.episodeNumber,
                    author = finalAuthor,
                    content = cleanContent,
                    rating = safeRating,
                    createdAt = System.currentTimeMillis(),
                    isPublic = true,
                    likesCount = 0,
                    isSyncedToGoogle = publishedRemotely
                )
            )

            val updatedComments = fetchEpisodeComments(
                epState.mediaId,
                epState.seasonNumber,
                epState.episodeNumber
            )
            _episodeDetailsState.update { it.copy(comments = updatedComments) }
            _statusMessage.value = if (publishedRemotely) {
                "Komentarz opublikowany w chmurze społeczności!"
            } else {
                "Komentarz zapisany lokalnie."
            }
            scheduleAutoSync()
        }
    }

    fun likeComment(localCommentId: Long?, remoteCommentId: Long? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (localCommentId != null) {
                commentDao.incrementLikes(localCommentId)
            }
            if (remoteCommentId != null) {
                try {
                    SupabaseClient.apiService?.incrementLike(SupabaseLikeRequest(remoteCommentId))
                } catch (_: Exception) {
                    // offline
                }
            }

            val currentMedia = _selectedMediaState.value.mediaEntity
            if (currentMedia != null) {
                val updatedMediaComments = fetchCombinedComments(
                    currentMedia.id,
                    _selectedMediaState.value.isMovie
                )
                _selectedMediaState.update { it.copy(comments = updatedMediaComments) }
            }

            val epState = _episodeDetailsState.value
            if (epState.isVisible && epState.mediaId != 0L) {
                val updatedEpComments = fetchEpisodeComments(
                    epState.mediaId,
                    epState.seasonNumber,
                    epState.episodeNumber
                )
                _episodeDetailsState.update { it.copy(comments = updatedEpComments) }
            }
            scheduleAutoSync()
        }
    }

    private suspend fun fetchRemoteSupabaseComments(
        mediaId: Long,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<CombinedComment> {
        val api = SupabaseClient.apiService ?: return emptyList()
        return try {
            api.getComments(
                mediaIdFilter = "eq.$mediaId",
                seasonFilter = "eq.$seasonNumber",
                episodeFilter = "eq.$episodeNumber"
            ).mapNotNull { dto ->
                val rid = dto.id ?: return@mapNotNull null
                CombinedComment(
                    id = "supa_$rid",
                    localId = null,
                    remoteId = rid,
                    mediaId = dto.mediaId,
                    author = dto.author,
                    content = dto.content,
                    rating = dto.rating,
                    dateString = dto.createdAt?.take(16)?.replace("T", " ") ?: "",
                    isFromTmdb = false,
                    isLocalUser = false,
                    isPublic = true,
                    likesCount = dto.likesCount
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchEpisodeComments(
        mediaId: Long,
        seasonNumber: Int,
        episodeNumber: Int
    ): List<CombinedComment> {
        val df = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        val remote = fetchRemoteSupabaseComments(mediaId, seasonNumber, episodeNumber)
        val remoteKeys = remote.map { "${it.author}|${it.content}" }.toSet()

        val localEntities = commentDao.getCommentsForEpisodeDirect(mediaId, seasonNumber, episodeNumber)
        val local = localEntities
            .filter { "${it.author}|${it.content}" !in remoteKeys }
            .map { entity ->
                CombinedComment(
                    id = "ep_local_${entity.id}",
                    localId = entity.id,
                    remoteId = null,
                    mediaId = entity.mediaId,
                    author = entity.author,
                    content = entity.content,
                    rating = entity.rating,
                    dateString = df.format(Date(entity.createdAt)),
                    isFromTmdb = false,
                    isLocalUser = true,
                    isPublic = entity.isPublic,
                    likesCount = entity.likesCount
                )
            }
        return remote + local
    }

    fun addComment(content: String, rating: Int, authorName: String = syncManager.userNickname.value) {
        val current = _selectedMediaState.value
        val media = current.mediaEntity ?: return
        if (content.isBlank()) return

        val finalAuthor = authorName.trim().ifBlank { syncManager.userNickname.value }
        val cleanContent = content.trim()
        val safeRating = rating.coerceIn(1, 10)
        syncManager.setUserNickname(finalAuthor)

        viewModelScope.launch(Dispatchers.IO) {
            var publishedRemotely = false
            try {
                SupabaseClient.apiService?.insertComment(
                    SupabaseInsertCommentRequest(
                        mediaId = media.id,
                        seasonNumber = 0,
                        episodeNumber = 0,
                        author = finalAuthor,
                        content = cleanContent,
                        rating = safeRating
                    )
                )
                publishedRemotely = SupabaseClient.isConfigured
            } catch (_: Exception) {
                // brak sieci – zapisz lokalnie
            }

            val newComment = CommentEntity(
                mediaId = media.id,
                seasonNumber = 0,
                episodeNumber = 0,
                author = finalAuthor,
                content = cleanContent,
                rating = safeRating,
                createdAt = System.currentTimeMillis(),
                isPublic = true,
                likesCount = 0,
                isSyncedToGoogle = publishedRemotely
            )
            commentDao.insertComment(newComment)

            val updatedComments = fetchCombinedComments(media.id, current.isMovie)
            val userRatings = updatedComments.filter { !it.isFromTmdb && it.rating != null }.mapNotNull { it.rating }
            _selectedMediaState.update {
                it.copy(
                    comments = updatedComments,
                    userAverageRating = if (userRatings.isNotEmpty()) userRatings.average() else null,
                    userRatingsCount = userRatings.size
                )
            }
            _statusMessage.value = if (publishedRemotely) {
                "Opinia opublikowana w chmurze społeczności!"
            } else {
                "Opinia zapisana lokalnie."
            }
            scheduleAutoSync()
        }
    }

    private suspend fun fetchCombinedComments(mediaId: Long, isMovie: Boolean): List<CombinedComment> {
        val remoteSupabase = fetchRemoteSupabaseComments(mediaId, 0, 0)
        val remoteKeys = remoteSupabase.map { "${it.author}|${it.content}" }.toSet()

        val localEntities = commentDao.getCommentsForMediaDirect(mediaId)
        val localCombined = localEntities
            .filter { "${it.author}|${it.content}" !in remoteKeys }
            .map { entity ->
                val df = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                CombinedComment(
                    id = "local_${entity.id}",
                    localId = entity.id,
                    remoteId = null,
                    mediaId = entity.mediaId,
                    author = entity.author,
                    content = entity.content,
                    rating = entity.rating,
                    dateString = df.format(Date(entity.createdAt)),
                    isFromTmdb = false,
                    isLocalUser = true,
                    isPublic = entity.isPublic,
                    likesCount = entity.likesCount
                )
            }

        val tmdbCombined = try {
            val response = if (isMovie) tmdbApi.getMovieReviews(mediaId) else tmdbApi.getTvReviews(mediaId)
            response.results.map { review ->
                CombinedComment(
                    id = "tmdb_${review.id}",
                    localId = null,
                    remoteId = null,
                    mediaId = mediaId,
                    author = review.author,
                    content = review.content,
                    rating = review.authorDetails?.rating?.toInt(),
                    dateString = review.createdAt?.take(10) ?: "",
                    isFromTmdb = true,
                    isLocalUser = false,
                    isPublic = true,
                    likesCount = 0
                )
            }
        } catch (_: Exception) {
            emptyList()
        }

        return remoteSupabase + localCombined + tmdbCombined
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        syncManager.setAutoSyncEnabled(enabled)
        if (enabled) {
            triggerGoogleSync()
        }
    }

    fun setSystemCalendarEnabled(context: Context, enabled: Boolean) {
        syncManager.setSystemCalendarEnabled(enabled)
        if (enabled) {
            viewModelScope.launch(Dispatchers.IO) {
                val count = SystemCalendarHelper.syncUpcomingToSystemCalendar(
                    context = context,
                    groups = _calendarGroups.value
                )
                _statusMessage.value = if (count > 0) {
                    "Dodano $count premier do kalendarza systemowego."
                } else {
                    "Kalendarz systemowy aktywny – premiery będą zapisywane automatycznie."
                }
            }
        }
    }

    fun backupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = syncManager.exportBackupToUri(uri)
            _statusMessage.value = result.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: "Błąd zapisu kopii zapasowej." }
            )
        }
    }

    fun restoreFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = syncManager.restoreBackupFromUri(uri)
            _statusMessage.value = result.fold(
                onSuccess = {
                    loadCalendarUpcoming()
                    loadRecommendations()
                    it
                },
                onFailure = { it.localizedMessage ?: "Błąd przywracania kopii." }
            )
        }
    }

    fun exportToCsv(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val shareIntent = exportCsvUseCase.exportToCsvIntent(context)
                val chooser = android.content.Intent.createChooser(shareIntent, "Eksportuj historię CSV").apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            } catch (e: Exception) {
                _statusMessage.value = "Błąd eksportu CSV: ${e.localizedMessage ?: "Nieznany błąd"}"
            }
        }
    }

    fun triggerGoogleSync() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshLibraryMetadataFromTmdb()
            loadCalendarUpcoming()
            val result = syncManager.syncWithCloud()
            _statusMessage.value = result.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: "Błąd synchronizacji." }
            )
        }
    }

    fun onGoogleAccountPicked(accountEmail: String, photoUrl: String? = null) {
        val cleaned = accountEmail.trim()
        if (cleaned.isBlank()) return
        val derivedNick = syncManager.deriveNicknameFromGoogleEmail(cleaned)
        val resolvedPhoto = photoUrl?.takeIf { it.isNotBlank() } ?: run {
            val md5 = java.security.MessageDigest.getInstance("MD5")
                .digest(cleaned.lowercase(Locale.US).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            "https://www.gravatar.com/avatar/$md5?s=200&d=404"
        }
        syncManager.onSignInSuccess(
            email = cleaned,
            displayName = derivedNick,
            photoUrl = resolvedPhoto
        )
        // Przydziel unikatowy, krótki 6-znakowy kod powiązany z tym kontem Google
        val assignedCode = syncManager.assignUniqueCodeForAccount(cleaned)
        viewModelScope.launch(Dispatchers.IO) {
            // Najpierw spróbuj pobrać i scalić kopię seriali/filmów z chmury Google!
            val restoreRes = syncManager.restoreFromGoogleCloud(cleaned)
            val restoredCount = restoreRes.getOrDefault(0)
            if (restoredCount > 0) {
                refreshLibraryMetadataFromTmdb()
                loadCalendarUpcoming()
                loadRecommendations()
                _statusMessage.value = "Połączono ($derivedNick • kod: $assignedCode) i wczytano $restoredCount tytułów!"
            } else {
                _statusMessage.value = "Połączono ($derivedNick • Twój kod: $assignedCode)!"
            }
            // Opublikuj profil i pobierz wzajemnych znajomych
            syncMutualFriendsFromCloud()
            // Następnie zapisz scalony stan z powrotem w chmurze
            syncManager.performSync()
        }
    }

    fun disconnectGoogleAccount() {
        syncManager.signOut()
        _statusMessage.value = "Odłączono konto Google."
    }

    fun connectFacebookAccount(customName: String? = null) {
        val name = customName?.trim()?.takeIf { it.isNotBlank() } ?: syncManager.userNickname.value
        syncManager.connectFacebook(name)
        _statusMessage.value = "Połączono profil Facebook ($name)."
    }

    fun syncWithFacebook(context: Context) {
        syncManager.markFacebookSynced()
        val inviteText = buildFacebookInviteMessage()
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, inviteText)
        }
        val chooser = android.content.Intent.createChooser(
            shareIntent,
            "Synchronizuj profil przez Facebooka / Messengera"
        ).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
        _statusMessage.value = "Zsynchronizowano profil Facebook (${syncManager.userNickname.value})."
    }

    fun disconnectFacebookAccount() {
        syncManager.disconnectFacebook()
        _statusMessage.value = "Odłączono Facebooka."
    }

    /**
     * Przełącza status „Wstrzymano oglądanie” dla serialu – wstrzymane seriale znikają ze strony głównej
     * i trafiają do osobnego filtra „Wstrzymane”.
     */
    fun toggleMediaPaused() {
        val current = _selectedMediaState.value.mediaEntity ?: return
        val newPaused = !current.isPaused
        val updated = current.copy(
            isPaused = newPaused,
            inLibrary = if (newPaused) true else current.inLibrary
        )
        viewModelScope.launch(Dispatchers.IO) {
            val existing = mediaDao.getMediaByIdDirect(updated.id)
            if (existing == null) {
                mediaDao.insertMedia(updated)
            } else {
                mediaDao.updateMedia(updated)
            }
            _selectedMediaState.update { it.copy(mediaEntity = updated) }
            scheduleAutoSync()
            loadCalendarUpcoming()
            _statusMessage.value = if (newPaused) {
                "Wstrzymano oglądanie: ${updated.title}"
            } else {
                "Wznowiono oglądanie: ${updated.title}"
            }
        }
    }

    /**
     * Trwale wyłącza lub przywraca dany serial/film z sekcji proponowanych (Główna i Szukaj).
     */
    fun toggleExcludeFromRecommendations(
        mediaId: Long,
        title: String,
        mediaType: String = "tv",
        posterPath: String? = null
    ) {
        val alreadyExcluded = mediaId in syncManager.excludedRecommendationIds.value
        if (alreadyExcluded) {
            syncManager.unexcludeFromRecommendations(mediaId)
            _statusMessage.value = "Przywrócono do proponowanych: $title"
            loadRecommendations()
        } else {
            syncManager.excludeFromRecommendations(
                ExcludedRecommendationItem(
                    id = mediaId,
                    title = title,
                    mediaType = mediaType,
                    posterPath = posterPath
                )
            )
            _dismissedDiscoveryIds.update { it + mediaId }
            _recommendations.update { list -> list.filterNot { it.id == mediaId } }
            _statusMessage.value = "Wyłączono z proponowanych: $title"
        }
    }

    fun markDiscoveryCardWatched(item: TmdbSearchResult) {
        if (isUnreleasedDate(item.effectiveDate)) {
            _statusMessage.value = "„${item.displayTitle}” nie miał jeszcze premiery (${item.effectiveDate})."
            return
        }
        discoverySwipeHistory.addLast(item to "watched")
        _canUndoDiscoverySwipe.value = true
        _dismissedDiscoveryIds.update { it + item.id }
        quickMarkSearchItemWatched(item)?.let { job ->
            pendingDiscoveryJobs[item.id] = job
            job.invokeOnCompletion { pendingDiscoveryJobs.remove(item.id, job) }
        }
    }

    fun undoLastDiscoverySwipe() {
        val last = discoverySwipeHistory.removeLastOrNull() ?: return
        _canUndoDiscoverySwipe.value = discoverySwipeHistory.isNotEmpty()
        val (item, action) = last

        _dismissedDiscoveryIds.update { it - item.id }
        when (action) {
            "left" -> {
                syncManager.unexcludeFromRecommendations(item.id)
            }
            "right" -> {
                pendingDiscoveryJobs.remove(item.id)?.cancel()
                viewModelScope.launch(Dispatchers.IO) {
                    val existing = mediaDao.getMediaByIdDirect(item.id)
                    val hasRecords = watchDao.getRecordsForMediaDirect(item.id).isNotEmpty()
                    if (existing != null && existing.inLibrary && !hasRecords) {
                        mediaDao.updateMedia(existing.copy(inLibrary = false))
                    }
                }
            }
            "watched" -> {
                // Anuluj ewentualny zapis w toku, usuń dodane rekordy obejrzenia i zdejmij z biblioteki,
                // aby karta natychmiast wróciła na sam wierzch talii
                pendingDiscoveryJobs.remove(item.id)?.cancel()
                viewModelScope.launch(Dispatchers.IO) {
                    watchDao.deleteAllRecordsForMedia(item.id)
                    val existing = mediaDao.getMediaByIdDirect(item.id)
                    if (existing != null && existing.inLibrary) {
                        mediaDao.updateMedia(existing.copy(inLibrary = false))
                    }
                    scheduleAutoSync()
                }
            }
        }
        // Przywróć cofniętą kartę dokładnie na sam wierzch talii
        _recommendations.update { list ->
            listOf(item) + list.filterNot { it.id == item.id }
        }
    }

    fun excludeRecommendationItem(item: TmdbSearchResult, silent: Boolean = false) {
        discoverySwipeHistory.addLast(item to "left")
        _canUndoDiscoverySwipe.value = true
        val prevDislikes = syncManager.dislikedGenreCounts.value
        val genres = item.genreIds.orEmpty()
        syncManager.excludeFromRecommendations(
            ExcludedRecommendationItem(
                id = item.id,
                title = item.displayTitle,
                mediaType = item.effectiveMediaType,
                posterPath = item.posterPath,
                genreIds = genres
            )
        )
        val newDislikes = syncManager.dislikedGenreCounts.value
        _dismissedDiscoveryIds.update { it + item.id }
        _recommendations.update { list -> list.filterNot { it.id == item.id } }

        val newlyBlocked = genres.any { gid -> (prevDislikes[gid] ?: 0) < 10 && (newDislikes[gid] ?: 0) >= 10 }
        if (newlyBlocked) {
            // Dociągnij nowe karty na koniec talii (bez zmieniania karty na wierzchu!)
            loadMoreDiscoveryCards()
        }
        // Zapisz odrzucone propozycje w tle do kopii zapasowej (aby przetrwały aktualizacje!)
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1200)
            syncManager.performSync()
        }
        if (!silent) {
            _statusMessage.value = if (newlyBlocked) {
                "Wyłączono ${item.displayTitle} i ograniczono tę kategorię w proponowanych."
            } else {
                "Wyłączono z proponowanych: ${item.displayTitle}"
            }
        }
    }

    fun restoreExcludedRecommendation(mediaId: Long) {
        val existing = syncManager.excludedRecommendations.value.firstOrNull { it.id == mediaId }
        syncManager.unexcludeFromRecommendations(mediaId)
        _dismissedDiscoveryIds.update { it - mediaId }
        _statusMessage.value = "Przywrócono do proponowanych: ${existing?.title ?: "tytuł"}"
        loadRecommendations()
    }

    fun clearAllExcludedRecommendations() {
        syncManager.clearExcludedRecommendations()
        _dismissedDiscoveryIds.value = emptySet()
        _statusMessage.value = "Przywrócono wszystkie wyłączone propozycje."
        loadRecommendations()
    }
}
