package pl.wsb.watchtime.domain.usecase

import android.content.Context
import android.content.Intent
import pl.wsb.watchtime.data.export.CsvExporter
import pl.wsb.watchtime.data.local.dao.CommentDao
import pl.wsb.watchtime.data.local.dao.MediaDao
import pl.wsb.watchtime.data.local.dao.WatchRecordDao

class ExportCsvUseCase(
    private val mediaDao: MediaDao,
    private val watchRecordDao: WatchRecordDao,
    private val commentDao: CommentDao
) {
    suspend fun createExportRows(): List<CsvExporter.ExportRow> {
        val records = watchRecordDao.getAllRecordsDirect()
        val allComments = commentDao.getAllCommentsDirect()
        val commentsByMedia = allComments.groupBy { it.mediaId }

        val rows = mutableListOf<CsvExporter.ExportRow>()

        for (rec in records) {
            val media = mediaDao.getMediaByIdDirect(rec.mediaId)
            val title = media?.title ?: "Pozycja #${rec.mediaId}"
            val type = if (media?.mediaType == "tv") "Serial" else "Film"

            // Pobierz ostatni komentarz/ocenę użytkownika dla tego tytułu jeśli istnieje
            val comment = commentsByMedia[rec.mediaId]?.firstOrNull()

            rows.add(
                CsvExporter.ExportRow(
                    type = type,
                    title = title,
                    season = rec.seasonNumber,
                    episode = rec.episodeNumber,
                    episodeTitle = rec.episodeTitle ?: "",
                    watchedAt = rec.watchedAt,
                    durationMinutes = rec.durationMinutes,
                    userRating = comment?.rating,
                    userComment = comment?.content
                )
            )
        }

        return rows
    }

    suspend fun exportToCsvIntent(context: Context): Intent {
        val rows = createExportRows()
        return CsvExporter.exportAndCreateShareIntent(context, rows)
    }
}
