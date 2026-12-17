package pl.wsb.watchtime.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.wsb.watchtime.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class GitHubReleaseDto(
    @SerializedName("tag_name") val tagName: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerializedName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto>? = emptyList()
)

data class GitHubAssetDto(
    val name: String? = null,
    val size: Long = 0L,
    @SerializedName("browser_download_url") val downloadUrl: String? = null
)

data class AvailableUpdate(
    val latestVersion: String,
    val currentVersion: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String
)

sealed class UpdateUiState {
    object Idle : UpdateUiState()
    object Checking : UpdateUiState()
    object UpToDate : UpdateUiState()
    data class UpdateAvailable(val update: AvailableUpdate) : UpdateUiState()
    data class Downloading(val update: AvailableUpdate, val progress: Float) : UpdateUiState()
    data class ReadyToInstall(val update: AvailableUpdate, val apkFile: File) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

/**
 * Sprawdza dostępność nowszych wydań WatchTime na GitHub Releases,
 * pobiera plik APK z paskiem postępu i uruchamia instalator systemu Android.
 */
object AppUpdateManager {

    private const val ALL_RELEASES_URL =
        "https://api.github.com/repos/NickyMB/WatchTime/releases?per_page=30"

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkForUpdate(): Result<AvailableUpdate?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(ALL_RELEASES_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "WatchTime-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val bodyStr = response.body?.string().orEmpty()
                val listType = object : TypeToken<List<GitHubReleaseDto>>() {}.type
                val releases: List<GitHubReleaseDto> = gson.fromJson(bodyStr, listType) ?: emptyList()

                val currentVersion = BuildConfig.VERSION_NAME
                val newerReleases = releases
                    .filter { !it.draft && !it.prerelease && !it.tagName.isNullOrBlank() }
                    .filter { isNewerVersion(it.tagName!!, currentVersion) }
                    .sortedWith { a, b -> compareVersions(b.tagName!!, a.tagName!!) }

                if (newerReleases.isEmpty()) {
                    return@withContext Result.success(null)
                }

                // Najnowsze wydanie, które ma już zbudowany plik APK
                val latestWithApk = newerReleases.firstOrNull { rel ->
                    rel.assets.orEmpty().any { it.name?.endsWith(".apk", ignoreCase = true) == true }
                } ?: return@withContext Result.success(null)

                val remoteTag = latestWithApk.tagName!!.trim()
                val assets = latestWithApk.assets.orEmpty()
                val apkAsset = assets.firstOrNull { it.name.equals("WatchTime.apk", ignoreCase = true) }
                    ?: assets.firstOrNull { it.name?.endsWith(".apk", ignoreCase = true) == true }
                val downloadUrl = apkAsset?.downloadUrl
                    ?: return@withContext Result.success(null)

                // Złóż pełny changelog ze WSZYSTKICH pośrednich wersji (np. od 1.2.2 do 1.2.9)
                val includedReleases = newerReleases.filter { rel ->
                    compareVersions(rel.tagName!!, remoteTag) <= 0
                }
                val combinedNotes = buildString {
                    includedReleases.forEachIndexed { idx, rel ->
                        val tag = rel.tagName?.trim().orEmpty()
                        if (idx > 0) append("\n\n")
                        append("━━━ $tag ━━━\n")
                        val cleanedBody = cleanReleaseNotes(rel.body)
                        append(cleanedBody.ifBlank { "Nowa wersja WatchTime ($tag)." })
                    }
                }

                Result.success(
                    AvailableUpdate(
                        latestVersion = remoteTag.removePrefix("v").removePrefix("V"),
                        currentVersion = currentVersion,
                        releaseNotes = combinedNotes,
                        apkDownloadUrl = downloadUrl,
                        releasePageUrl = latestWithApk.htmlUrl
                            ?: "https://github.com/NickyMB/WatchTime/releases/latest"
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun cleanReleaseNotes(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.lines()
            .filterNot { line ->
                val t = line.trim()
                t.startsWith("## What's Changed", ignoreCase = true) ||
                    t.startsWith("**Full Changelog**", ignoreCase = true)
            }
            .joinToString("\n") { line ->
                line.trim()
                    .replace(Regex("\\s+by\\s+@\\S+\\s+in\\s+https://\\S+"), "")
                    .replace(Regex("^\\*\\s+"), "• ")
            }
            .trim()
    }

    internal fun compareVersions(vA: String, vB: String): Int {
        val aParts = vA.trim().removePrefix("v").removePrefix("V")
            .split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val bParts = vB.trim().removePrefix("v").removePrefix("V")
            .split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val a = aParts.getOrElse(i) { 0 }
            val b = bParts.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updatesDir, "WatchTime-update.apk")
            if (targetFile.exists()) targetFile.delete()

            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "WatchTime-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Błąd pobierania: HTTP ${response.code}"))
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Pusta odpowiedź serwera."))

                val totalBytes = body.contentLength().coerceAtLeast(1L)
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                        output.flush()
                    }
                }
            }
            Result.success(targetFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remoteParts = remoteTag.removePrefix("v").removePrefix("V")
            .split(".")
            .map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
        val currentParts = currentVersion.removePrefix("v").removePrefix("V")
            .split(".")
            .map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }
}
