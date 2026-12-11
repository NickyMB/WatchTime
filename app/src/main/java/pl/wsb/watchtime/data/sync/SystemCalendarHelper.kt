package pl.wsb.watchtime.data.sync

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import pl.wsb.watchtime.domain.model.UpcomingGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Zapisuje nadchodzące premiery odcinków do systemowego kalendarza Androida.
 */
object SystemCalendarHelper {

    fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun syncUpcomingToSystemCalendar(context: Context, groups: List<UpcomingGroup>): Int {
        if (!hasCalendarPermission(context)) return 0

        val calendarId = getPrimaryCalendarId(context) ?: return 0
        val isoFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        var addedCount = 0

        for (group in groups) {
            val date = try {
                if (group.dateIso.isNotBlank()) isoFormat.parse(group.dateIso) else null
            } catch (_: Exception) {
                null
            } ?: continue

            for (episode in group.episodes) {
                val title = "WatchTime: ${episode.showTitle} (${episode.episodeCodeAndTitle})"
                if (eventAlreadyExists(context, calendarId, title)) continue

                val startCal = Calendar.getInstance().apply {
                    time = date
                    set(Calendar.HOUR_OF_DAY, 20)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }
                val endCal = (startCal.clone() as Calendar).apply {
                    add(Calendar.MINUTE, 45)
                }

                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, startCal.timeInMillis)
                    put(CalendarContract.Events.DTEND, endCal.timeInMillis)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.DESCRIPTION, "Premiera odcinka dodana automatycznie przez WatchTime.")
                    put(CalendarContract.Events.CALENDAR_ID, calendarId)
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                }

                try {
                    context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                    addedCount++
                } catch (_: Exception) {
                    // ignoruj pojedyncze błędy zapisu
                }
            }
        }
        return addedCount
    }

    private fun getPrimaryCalendarId(context: Context): Long? {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val cursor = context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            null
        ) ?: return null

        cursor.use {
            if (it.moveToFirst()) {
                return it.getLong(0)
            }
        }
        return null
    }

    private fun eventAlreadyExists(context: Context, calendarId: Long, title: String): Boolean {
        val projection = arrayOf(CalendarContract.Events._ID)
        val cursor = context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.TITLE} = ?",
            arrayOf(calendarId.toString(), title),
            null
        ) ?: return false

        cursor.use {
            return it.count > 0
        }
    }
}
