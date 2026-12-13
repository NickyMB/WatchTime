package pl.wsb.watchtime.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessage by viewModel.statusMessage.collectAsState()

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
            viewModel.clearStatusMessage()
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
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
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
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Search.route) {
                SearchScreen(
                    viewModel = viewModel,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Upcoming.route) {
                UpcomingScreen(
                    viewModel = viewModel,
                    onNavigateToMedia = { id, type ->
                        navController.navigate("media_details/$id/$type")
                    }
                )
            }
            composable(Screen.Stats.route) {
                StatsScreen(
                    viewModel = viewModel
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = viewModel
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
                    if (viewModel.selectedMediaState.value.mediaEntity?.id != mediaId) {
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
