package pl.wsb.watchtime

import org.junit.Assert.assertTrue
import org.junit.Test
import pl.wsb.watchtime.data.export.CsvExporter

class CsvExportTest {

    @Test
    fun `test csv generation format and escaping`() {
        val rows = listOf(
            CsvExporter.ExportRow(
                type = "Serial",
                title = "Gra o Tron",
                season = 1,
                episode = 1,
                episodeTitle = "Winter Is Coming",
                watchedAt = 1600000000000L,
                durationMinutes = 62,
                userRating = 10,
                userComment = "Genialny odcinek pilotowy, pełen intryg!"
            ),
            CsvExporter.ExportRow(
                type = "Film",
                title = "Incepcja",
                season = 0,
                episode = 0,
                episodeTitle = "Seans kinowy",
                watchedAt = 1600000000000L,
                durationMinutes = 148,
                userRating = 9,
                userComment = "Film z cytatem: \"You mustn't be afraid to dream a little bigger, darling.\""
            )
        )

        val csv = CsvExporter.generateCsvString(rows)

        // Sprawdzenie nagłówka i BOM
        assertTrue(csv.startsWith("\uFEFFTyp,Tytuł,Sezon,Odcinek,TytułOdcinka,DataObejrzenia,CzasTrwaniaMin,OcenaUzytkownika,KomentarzUzytkownika"))
        
        // Sprawdzenie obecności wpisu serialu
        assertTrue(csv.contains("Gra o Tron"))
        assertTrue(csv.contains("Winter Is Coming"))
        assertTrue(csv.contains("62"))
        assertTrue(csv.contains("10"))

        // Sprawdzenie poprawnego escapowania cudzysłowów w komentarzu
        assertTrue(csv.contains("\"\"You mustn't be afraid to dream a little bigger, darling.\"\""))
    }
}
