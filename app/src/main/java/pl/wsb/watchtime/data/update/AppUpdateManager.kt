package pl.wsb.watchtime.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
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

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/NickyMB/WatchTime/releases/latest"

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkForUpdate(): Result<AvailableUpdate?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "WatchTime-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val bodyStr = response.body?.string().orEmpty()
                val dto = gson.fromJson(bodyStr, GitHubReleaseDto::class.java)
                    ?: return@withContext Result.success(null)

                val remoteTag = dto.tagName?.trim().orEmpty()
                if (remoteTag.isBlank()) return@withContext Result.success(null)

                val currentVersion = BuildConfig.VERSION_NAME
                if (!isNewerVersion(remoteTag, currentVersion)) {
                    return@withContext Result.success(null)
                }

                val assets = dto.assets.orEmpty()
                val apkAsset = assets.firstOrNull { it.name.equals("WatchTime.apk", ignoreCase = true) }
                    ?: assets.firstOrNull { it.name?.endsWith(".apk", ignoreCase = true) == true }

                val downloadUrl = apkAsset?.downloadUrl
                    ?: return@withContext Result.success(null)

                Result.success(
                    AvailableUpdate(
                        latestVersion = remoteTag.removePrefix("v").removePrefix("V"),
                        currentVersion = currentVersion,
                        releaseNotes = dto.body?.takeIf { it.isNotBlank() }
                            ?: "Dostępna jest nowa wersja aplikacji WatchTime ($remoteTag).",
                        apkDownloadUrl = downloadUrl,
                        releasePageUrl = dto.htmlUrl ?: "https://github.com/NickyMB/WatchTime/releases/latest"
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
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
