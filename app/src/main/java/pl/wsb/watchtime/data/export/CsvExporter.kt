package pl.wsb.watchtime.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    data class ExportRow(
        val type: String,
        val title: String,
        val season: Int,
        val episode: Int,
        val episodeTitle: String,
        val watchedAt: Long,
        val durationMinutes: Int,
        val userRating: Int?,
        val userComment: String?
    )

    /**
     * Konwertuje listę wierszy do tekstu CSV z poprawnym escapowaniem znaków.
     */
    fun generateCsvString(rows: List<ExportRow>): String {
        val sb = StringBuilder()
        // Nagłówek CSV (zgodny ze standardem RFC 4180 i polskimi znakami UTF-8 z BOM)
        sb.append("\uFEFF") // UTF-8 BOM dla bezbłędnego otwierania w MS Excel
        sb.append("Typ,Tytuł,Sezon,Odcinek,TytułOdcinka,DataObejrzenia,CzasTrwaniaMin,OcenaUzytkownika,KomentarzUzytkownika\n")

        for (row in rows) {
            val formattedDate = dateFormat.format(Date(row.watchedAt))
            sb.append(escapeCsv(row.type)).append(",")
            sb.append(escapeCsv(row.title)).append(",")
            sb.append(if (row.season > 0) row.season.toString() else "-").append(",")
            sb.append(if (row.episode > 0) row.episode.toString() else "-").append(",")
            sb.append(escapeCsv(row.episodeTitle)).append(",")
            sb.append(escapeCsv(formattedDate)).append(",")
            sb.append(row.durationMinutes).append(",")
            sb.append(row.userRating?.toString() ?: "").append(",")
            sb.append(escapeCsv(row.userComment ?: "")).append("\n")
        }

        return sb.toString()
    }

    /**
     * Zapisuje wygenerowany CSV do pliku w pamięci cache i zwraca Intent systemowy do udostępnienia.
     */
    fun exportAndCreateShareIntent(context: Context, rows: List<ExportRow>): Intent {
        val csvContent = generateCsvString(rows)
        val exportDir = File(context.cacheDir, "exports")
        if (!exportDir.exists()) {
            exportDir.mkdirs()
        }

        val fileTimestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val csvFile = File(exportDir, "WatchTime_Export_$fileTimestamp.csv")

        FileWriter(csvFile).use { writer ->
            writer.write(csvContent)
        }

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            csvFile
        )

        return Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "Eksport historii seansów WatchTime")
            putExtra(Intent.EXTRA_TEXT, "Historia seansów i komentarzy wyeksportowana z aplikacji WatchTime.")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun escapeCsv(value: String): String {
        var str = value.replace("\r", " ").replace("\n", " ")
        if (str.contains(",") || str.contains("\"") || str.contains(";")) {
            str = str.replace("\"", "\"\"")
            return "\"$str\""
        }
        return str
    }
}
