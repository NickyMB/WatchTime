package pl.wsb.watchtime.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import pl.wsb.watchtime.BuildConfig
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import pl.wsb.watchtime.R
import pl.wsb.watchtime.data.update.AppUpdateManager
import pl.wsb.watchtime.data.update.UpdateUiState
import pl.wsb.watchtime.ui.screens.*
import pl.wsb.watchtime.ui.theme.DarkBackground
import pl.wsb.watchtime.ui.theme.DarkCard
import pl.wsb.watchtime.ui.theme.PurpleAccent
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

@Composable
fun WatchTimeNavGraph(
    viewModel: WatchTimeViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessage by viewModel.statusMessage.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsState()

    // Hoistowane stany przewijania dla każdej zakładki – gwarantują powrót do tego samego miejsca
    // po wyjściu z ekranu szczegółów filmu/serialu oraz płynne przewijanie na górę po kliknięciu aktywnej zakładki
    val coroutineScope = rememberCoroutineScope()
    val homeListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val upcomingListState = rememberLazyListState()
    val statsListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    val tabListStates: Map<String, LazyListState> = remember(
        homeListState, searchListState, upcomingListState, statsListState, settingsListState
    ) {
        mapOf(
            Screen.Home.route to homeListState,
            Screen.Search.route to searchListState,
            Screen.Upcoming.route to upcomingListState,
            Screen.Stats.route to statsListState,
            Screen.Settings.route to settingsListState
        )
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
            viewModel.clearStatusMessage()
        }
    }

    if (showUpdateDialog) {
        when (val st = updateState) {
            is UpdateUiState.UpdateAvailable -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkCard,
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFD5D2DF),
                    title = { Text("Nowa wersja WatchTime v${st.update.latestVersion}", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Zainstalowana: v${st.update.currentVersion} → Nowa: v${st.update.latestVersion}",
                                color = PurpleAccent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            if (BuildConfig.DEBUG) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Uwaga: masz wersję debug. Jeśli instalator pokaże „App not installed”, zapisz kopię w Ustawieniach, odinstaluj wersję debug i zainstaluj APK z GitHuba (jednorazowo).",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = st.update.releaseNotes,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.downloadAndInstallUpdate(context, st.update) },
                            colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                        ) {
                            Text("Pobierz i zainstaluj", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        androidx.compose.foundation.layout.Row {
                            TextButton(onClick = { viewModel.skipUpdateVersion(st.update.latestVersion) }) {
                                Text("Pomiń wersję", color = Color(0xFFFFB74D))
                            }
                            TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                                Text("Później", color = Color(0xFF9C98A8))
                            }
                        }
                    }
                )
            }
            is UpdateUiState.Downloading -> {
                AlertDialog(
                    onDismissRequest = {},
                    containerColor = DarkCard,
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFD5D2DF),
                    title = { Text("Pobieranie v${st.update.latestVersion}...", fontWeight = FontWeight.Bold) },
                    text = {
                        Column {
                            LinearProgressIndicator(
                                progress = { st.progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = PurpleAccent
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("${(st.progress * 100).toInt()}%")
                        }
                    },
                    confirmButton = {}
                )
            }
            is UpdateUiState.ReadyToInstall -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkCard,
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFD5D2DF),
                    title = { Text("Aktualizacja gotowa", fontWeight = FontWeight.Bold) },
                    text = { Text("Pobrano WatchTime v${st.update.latestVersion}. Kliknij poniżej, aby uruchomić instalator.") },
                    confirmButton = {
                        Button(
                            onClick = { AppUpdateManager.installApk(context, st.apkFile) },
                            colors = ButtonDefaults.buttonColors(containerColor = PurpleAccent)
                        ) {
                            Text("Zainstaluj teraz", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("Zamknij", color = Color(0xFF9C98A8))
                        }
                    }
                )
            }
            else -> Unit
        }
    }

    Scaffold(
        containerColor = DarkBackground,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = DarkCard,
                    contentColor = Color.White,
                    actionColor = PurpleAccent
                )
            }
        },
        bottomBar = {
            if (currentRoute?.startsWith("media_details") != true) {
                NavigationBar(
                    containerColor = Color(0xFF1A1822),
                    tonalElevation = 0.dp
                ) {
                    Screen.bottomNavItems.forEach { screen ->
                        val selected = currentRoute == screen.route
                        val localizedLabel = when (screen) {
                            Screen.Home -> stringResource(R.string.nav_home)
                            Screen.Search -> stringResource(R.string.nav_search)
                            Screen.Upcoming -> stringResource(R.string.nav_upcoming)
                            Screen.Stats -> stringResource(R.string.nav_stats)
                            Screen.Settings -> stringResource(R.string.nav_settings)
                            else -> screen.title
                        }
                        NavigationBarItem(
                            icon = {
                                Icon(
                                    imageVector = screen.icon,
                                    contentDescription = localizedLabel
                                )
                            },
                            label = {
                                Text(
                                    text = localizedLabel,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            selected = selected,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = Color.White,
                                indicatorColor = Color(0xFF3E3852),
                                unselectedIconColor = Color(0xFF9C98A8),
                                unselectedTextColor = Color(0xFF9C98A8)
                            ),
                            onClick = {
                                if (selected) {
                                    coroutineScope.launch {
                                        tabListStates[screen.route]?.animateScrollToItem(0)
                                    }
                                } else {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Home.route) {
                HomeScreen(
                    viewModel = viewModel,
                    listState = homeListState,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Search.route) {
                SearchScreen(
                    viewModel = viewModel,
                    listState = searchListState,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Upcoming.route) {
                UpcomingScreen(
                    viewModel = viewModel,
                    listState = upcomingListState,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Stats.route) {
                StatsScreen(
                    viewModel = viewModel,
                    listState = statsListState,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = viewModel,
                    listState = settingsListState,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(
                route = "media_details/{mediaId}/{mediaType}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.LongType },
                    navArgument("mediaType") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val mediaId = backStackEntry.arguments?.getLong("mediaId") ?: 0L
                val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "tv"
                LaunchedEffect(mediaId, mediaType) {
                    val cur = viewModel.selectedMediaState.value
                    val wantMovie = mediaType == "movie"
                    if (cur.mediaEntity?.id != mediaId || cur.isMovie != wantMovie) {
                        viewModel.selectMedia(mediaId, mediaType)
                    }
                }
                MediaDetailsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
