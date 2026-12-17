package pl.wsb.watchtime.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Home : Screen("home", "Główna", Icons.Default.Home)
    object Search : Screen("search", "Szukaj", Icons.Default.Search)
    object Upcoming : Screen("upcoming", "Nadchodzące", Icons.Default.MoveToInbox)
    object Stats : Screen("stats", "Statystyki", Icons.Default.BarChart)
    object Settings : Screen("settings", "Ustawienia", Icons.Default.Settings)

    // Zachowane dla kompatybilności
    object Dashboard : Screen("home", "Główna", Icons.Default.Home)
    object Discover : Screen("search", "Szukaj", Icons.Default.Search)
    object Profile : Screen("settings", "Ustawienia", Icons.Default.Settings)

    companion object {
        val bottomNavItems: List<Screen>
            get() = listOf(Home, Search, Upcoming, Stats, Settings)
    }
}
