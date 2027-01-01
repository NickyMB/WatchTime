package pl.wsb.watchtime.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import pl.wsb.watchtime.domain.model.MonthlyWatchBar
import pl.wsb.watchtime.domain.model.ViewerTasteProfile
import pl.wsb.watchtime.domain.model.WatchStats
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale

object WrappedCardExporter {

    fun computePersonality(stats: WatchStats, topGenre: String?, isPolish: Boolean): Pair<String, String> {
        return when {
            stats.totalMinutes >= 20000 -> if (isPolish) {
                "Legenda Maratonów 🔥" to "Prawdziwy weteran ekranu!"
            } else {
                "Binge Legend 🔥" to "A true screen-time veteran!"
            }
            stats.watchedMoviesCount > stats.watchedEpisodesCount / 3 && stats.watchedMoviesCount >= 10 -> if (isPolish) {
                "Koneser Kina 🎬" to "Wielki ekran to Twój żywioł."
            } else {
                "Cinema Connoisseur 🎬" to "Big-screen storytelling is your vibe."
            }
            stats.watchedEpisodesCount >= 100 -> if (isPolish) {
                "Serialomaniak 📺" to "Jeszcze tylko jeden odcinek..."
            } else {
                "Series Addict 📺" to "Just one more episode..."
            }
            !topGenre.isNullOrBlank() -> if (isPolish) {
                "Fan: $topGenre ✨" to "Wiesz dokładnie, co lubisz oglądać."
            } else {
                "$topGenre Enthusiast ✨" to "You know exactly what you love."
            }
            else -> if (isPolish) {
                "Odkrywca Ekranu 🌟" to "Twoja przygoda dopiero się rozkręca!"
            } else {
                "Screen Explorer 🌟" to "Your watch journey is just getting started!"
            }
        }
    }

    /**
     * Renderuje pionową kartę podsumowania 1080x1920 w stylu Spotify Wrapped i udostępnia jako PNG.
     */
    fun shareWrappedCard(
        context: Context,
        nickname: String,
        friendCode: String,
        stats: WatchStats,
        profile: ViewerTasteProfile,
        monthlyBars: List<MonthlyWatchBar>
    ) {
        val isPolish = Locale.getDefault().language == "pl"
        val year = profile.selectedYear ?: Calendar.getInstance().get(Calendar.YEAR)

        val width = 1080
        val height = 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Głębokie tło z gradientem (Spotify Wrapped vibe)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.parseColor("#140B29"),
                    Color.parseColor("#2E1459"),
                    Color.parseColor("#5A189A"),
                    Color.parseColor("#120E1D")
                ),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Dekoracyjne świetliste kule w tle
        val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.85f, height * 0.14f, 420f,
                Color.parseColor("#66E040FB"), Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.85f, height * 0.14f, 420f, orb1)

        val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.15f, height * 0.78f, 460f,
                Color.parseColor("#5500E5FF"), Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.15f, height * 0.78f, 460f, orb2)

        // Pędzle tekstowe i kart
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2BFFFFFF")
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#44FFFFFF")
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D0A2FF")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5CEE6")
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        // 2. Nagłówek: WATCHTIME WRAPPED 2027
        var y = 135f
        accentPaint.textSize = 34f
        canvas.drawText("WATCHTIME WRAPPED $year", 84f, y, accentPaint)

        y += 72f
        whiteBold.textSize = 64f
        canvas.drawText(nickname.take(20), 84f, y, whiteBold)

        // 3. Karta głównego czasu oglądania
        y += 56f
        val heroRect = RectF(72f, y, width - 72f, y + 310f)
        canvas.drawRoundRect(heroRect, 42f, 42f, cardPaint)
        canvas.drawRoundRect(heroRect, 42f, 42f, cardBorderPaint)

        accentPaint.textSize = 30f
        canvas.drawText(
            if (isPolish) "CZAS SPĘDZONY PRZED EKRANEM" else "TOTAL TIME WATCHING",
            116f, y + 72f, accentPaint
        )

        val formattedTime = WatchStats.formatMinutesLocalized(stats.totalMinutes, isPolish)
        whiteBold.textSize = if (formattedTime.length > 20) 56f else 70f
        canvas.drawText(formattedTime, 116f, y + 175f, whiteBold)

        mutedText.textSize = 32f
        val subTime = if (isPolish) {
            "Łącznie ${stats.totalMinutes} minut  •  ${stats.watchedEpisodesCount} odc.  •  ${stats.watchedMoviesCount} filmów"
        } else {
            "Total ${stats.totalMinutes} minutes  •  ${stats.watchedEpisodesCount} ep.  •  ${stats.watchedMoviesCount} movies"
        }
        canvas.drawText(subTime, 116f, y + 252f, mutedText)

        // 4. Karta Top 5 tytułów
        y += 352f
        val topTitles = profile.watchedTitlesInPeriod.take(5)
        val topCardHeight = if (topTitles.isNotEmpty()) 130f + topTitles.size * 78f else 190f
        val topRect = RectF(72f, y, width - 72f, y + topCardHeight)
        canvas.drawRoundRect(topRect, 42f, 42f, cardPaint)
        canvas.drawRoundRect(topRect, 42f, 42f, cardBorderPaint)

        accentPaint.textSize = 30f
        canvas.drawText(
            if (isPolish) "TWOJE TOP TYTUŁY" else "YOUR TOP TITLES",
            116f, y + 70f, accentPaint
        )

        if (topTitles.isEmpty()) {
            mutedText.textSize = 32f
            canvas.drawText(
                if (isPolish) "Oznacz obejrzane seriale i filmy!" else "Mark watched shows & movies!",
                116f, y + 135f, mutedText
            )
        } else {
            var rowY = y + 145f
            topTitles.forEachIndexed { idx, item ->
                whiteBold.textSize = 36f
                val rankColor = if (idx == 0) Color.parseColor("#FFD54F") else Color.parseColor("#BB86FC")
                val rankPaint = Paint(whiteBold).apply { color = rankColor }
                canvas.drawText("#${idx + 1}", 116f, rowY, rankPaint)

                val cleanTitle = if (item.title.length > 26) item.title.take(25) + "…" else item.title
                canvas.drawText(cleanTitle, 200f, rowY, whiteBold)

                val minsTxt = WatchStats.formatMinutesLocalized(item.totalMinutes, isPolish)
                mutedText.textSize = 28f
                val w = mutedText.measureText(minsTxt)
                canvas.drawText(minsTxt, width - 116f - w, rowY, mutedText)
                rowY += 78f
            }
        }

        // 5. Dwie mniejsze karty obok siebie: Ulubiony gatunek & Osobowość widza
        y += topCardHeight + 40f
        val halfW = (width - 144f - 30f) / 2f
        val leftRect = RectF(72f, y, 72f + halfW, y + 250f)
        val rightRect = RectF(72f + halfW + 30f, y, width - 72f, y + 250f)
        canvas.drawRoundRect(leftRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(leftRect, 36f, 36f, cardBorderPaint)
        canvas.drawRoundRect(rightRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(rightRect, 36f, 36f, cardBorderPaint)

        val topGenre = profile.genreSlices.firstOrNull()?.label
        val peakMonth = monthlyBars.maxByOrNull { it.minutes }?.monthLabel

        accentPaint.textSize = 26f
        canvas.drawText(if (isPolish) "TOP GATUNEK" else "TOP GENRE", leftRect.left + 36f, y + 66f, accentPaint)
        whiteBold.textSize = 40f
        canvas.drawText((topGenre ?: "—").take(14), leftRect.left + 36f, y + 138f, whiteBold)
        mutedText.textSize = 26f
        if (profile.ageRangeLabel.isNotBlank()) {
            canvas.drawText(
                if (isPolish) "Wiek widza: ${profile.ageRangeLabel}" else "Viewer age: ${profile.ageRangeLabel}",
                leftRect.left + 36f, y + 200f, mutedText
            )
        }

        canvas.drawText(if (isPolish) "NAJLEPSZY MIESIĄC" else "PEAK MONTH", rightRect.left + 36f, y + 66f, accentPaint)
        whiteBold.textSize = 40f
        canvas.drawText((peakMonth ?: "—").take(14), rightRect.left + 36f, y + 138f, whiteBold)
        mutedText.textSize = 26f
        val topPub = profile.publisherSlices.firstOrNull()?.label
        if (!topPub.isNullOrBlank()) {
            canvas.drawText(topPub.take(18), rightRect.left + 36f, y + 200f, mutedText)
        }

        // 6. Karta osobowości widza
        y += 290f
        val (personaTitle, personaDesc) = computePersonality(stats, topGenre, isPolish)
        val personaRect = RectF(72f, y, width - 72f, y + 210f)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(personaRect, 36f, 36f, cardBorderPaint)

        accentPaint.textSize = 26f
        canvas.drawText(if (isPolish) "TWÓJ STYL OGLĄDANIA" else "YOUR VIEWER VIBE", 116f, y + 62f, accentPaint)
        whiteBold.textSize = 44f
        canvas.drawText(personaTitle, 116f, y + 128f, whiteBold)
        mutedText.textSize = 28f
        canvas.drawText(personaDesc, 116f, y + 178f, mutedText)

        // 7. Stopka z kodem znajomego i nazwą aplikacji
        val footerY = height - 92f
        accentPaint.textSize = 30f
        canvas.drawText("WatchTime • TV Time Alternative", 84f, footerY, accentPaint)
        if (friendCode.isNotBlank()) {
            val codeLabel = if (isPolish) "Kod: $friendCode" else "Code: $friendCode"
            whiteBold.textSize = 30f
            val cw = whiteBold.measureText(codeLabel)
            canvas.drawText(codeLabel, width - 84f - cw, footerY, whiteBold)
        }

        // Zapis PNG do cacheDir i udostępnienie przez FileProvider
        val outFile = File(context.cacheDir, "watchtime_wrapped_$year.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                if (isPolish) {
                    "Moje WatchTime Wrapped $year: $formattedTime! Kod znajomego: $friendCode"
                } else {
                    "My WatchTime Wrapped $year: $formattedTime! Friend code: $friendCode"
                }
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(
                shareIntent,
                if (isPolish) "Udostępnij WatchTime Wrapped" else "Share WatchTime Wrapped"
            )
        )
    }
}
