package pl.wsb.watchtime.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pl.wsb.watchtime.MainActivity
import pl.wsb.watchtime.R

/**
 * Zarządza kategoriami (kanałami) powiadomień oraz skrótami do systemowych ustawień Androida
 * (język aplikacji, ustawienia powiadomień oraz poszczególne kategorie powiadomień).
 */
object NotificationHelper {

    const val GROUP_PREMIERES = "group_premieres"
    const val GROUP_ACTIVITY = "group_activity"

    const val CHANNEL_UPCOMING_EPISODES = "channel_upcoming_episodes"
    const val CHANNEL_UPCOMING_MOVIES = "channel_upcoming_movies"
    const val CHANNEL_SYNC_BACKUP = "channel_sync_backup"
    const val CHANNEL_COMMUNITY = "channel_community"

    /**
     * Rejestruje grupy i kategorie (kanały) powiadomień w systemie Android.
     * Wywoływane przy starcie aplikacji — dzięki temu kategorie od razu pojawiają się
     * w Ustawienia Androida -> Aplikacje -> WatchTime -> Powiadomienia -> Kategorie powiadomień.
     */
    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val groups = listOf(
            NotificationChannelGroup(
                GROUP_PREMIERES,
                context.getString(R.string.notif_group_premieres)
            ),
            NotificationChannelGroup(
                GROUP_ACTIVITY,
                context.getString(R.string.notif_group_activity)
            )
        )
        manager.createNotificationChannelGroups(groups)

        val channels = listOf(
            NotificationChannel(
                CHANNEL_UPCOMING_EPISODES,
                context.getString(R.string.notif_channel_episodes_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_episodes_desc)
                group = GROUP_PREMIERES
            },
            NotificationChannel(
                CHANNEL_UPCOMING_MOVIES,
                context.getString(R.string.notif_channel_movies_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_movies_desc)
                group = GROUP_PREMIERES
            },
            NotificationChannel(
                CHANNEL_SYNC_BACKUP,
                context.getString(R.string.notif_channel_sync_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_sync_desc)
                group = GROUP_ACTIVITY
            },
            NotificationChannel(
                CHANNEL_COMMUNITY,
                context.getString(R.string.notif_channel_community_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_community_desc)
                group = GROUP_ACTIVITY
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Otwiera ekran wyboru języka aplikacji w ustawieniach Androida (Android 13+ Per-App Language).
     */
    fun openAppLanguageSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    /**
     * Otwiera systemowe ustawienia powiadomień aplikacji WatchTime w Androidzie.
     */
    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    /**
     * Otwiera ustawienia konkretnej kategorii (kanału) powiadomień w Androidzie.
     */
    fun openChannelSettings(context: Context, channelId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // fallback poniżej
            }
        }
        openAppNotificationSettings(context)
    }

    /**
     * Wysyła testowe powiadomienie w kategorii "Nadchodzące odcinki".
     */
    fun sendTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        createNotificationChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_UPCOMING_EPISODES)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_channel_episodes_name))
            .setContentText("WatchTime: Nowy odcinek serialu czeka w kalendarzu premier!")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(1001, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
