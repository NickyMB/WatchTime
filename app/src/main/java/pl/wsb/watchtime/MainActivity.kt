package pl.wsb.watchtime

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import pl.wsb.watchtime.ui.navigation.WatchTimeNavGraph
import pl.wsb.watchtime.ui.theme.WatchTimeTheme
import pl.wsb.watchtime.ui.viewmodel.WatchTimeViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as WatchTimeApp
        val viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WatchTimeViewModel(
                        database = app.database,
                        syncManager = app.googleSyncManager
                    ) as T
                }
            }
        )[WatchTimeViewModel::class.java]

        setContent {
            WatchTimeTheme {
                WatchTimeNavGraph(viewModel = viewModel)
            }
        }
    }
}
