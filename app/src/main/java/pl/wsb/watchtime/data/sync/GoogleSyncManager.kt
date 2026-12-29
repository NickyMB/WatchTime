package pl.wsb.watchtime.data.sync

import android.app.backup.BackupManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import pl.wsb.watchtime.data.local.AppDatabase
import pl.wsb.watchtime.data.local.entity.CommentEntity
import pl.wsb.watchtime.data.local.entity.MediaEntity
import pl.wsb.watchtime.data.local.entity.WatchRecordEntity
import pl.wsb.watchtime.data.remote.SupabaseClient
import pl.wsb.watchtime.data.remote.SupabaseCloudBackupDto
import pl.wsb.watchtime.domain.model.FriendProfileItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class GoogleUserProfile(
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val idToken: String?
)

data class FacebookUserProfile(
    val displayName: String,
    val connectedAt: Long,
    val lastSyncTime: Long
)

data class ExcludedRecommendationItem(
    val id: Long,
    val title: String,
    val mediaType: String = "tv",
    val posterPath: String? = null,
    val genreIds: List<Int>? = emptyList()
)

data class SyncPayload(
    val version: Int = 3,
    val lastSyncTime: Long,
    val userEmail: String,
    val mediaItems: List<MediaEntity>,
    val watchRecords: List<WatchRecordEntity>,
    val comments: List<CommentEntity>,
    val excludedRecommendations: List<ExcludedRecommendationItem>? = null,
    val dislikedGenreCounts: Map<Int, Int>? = null
)

sealed class SyncState {
    object Idle : SyncState()
    object InProgress : SyncState()
    data class Success(val message: String, val lastSyncTime: Long) : SyncState()
    data class Error(val error: String) : SyncState()
}

/**
 * Menedżer automatycznej synchronizacji danych WatchTime oraz kopii zapasowej w chmurze
 * (działa w pełni automatycznie bez ręcznej konfiguracji i bez podawania kluczy API).
 */
class GoogleSyncManager(
    private val context: Context,
    private val database: AppDatabase
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("watchtime_sync_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    private val _currentUser = MutableStateFlow<GoogleUserProfile?>(loadSavedUser())
    val currentUser: StateFlow<GoogleUserProfile?> = _currentUser.asStateFlow()

    private val _facebookUser = MutableStateFlow<FacebookUserProfile?>(loadSavedFacebookUser())
    val facebookUser: StateFlow<FacebookUserProfile?> = _facebookUser.asStateFlow()

    private val _syncState = MutableStateFlow<SyncState>(
        prefs.getLong("last_sync_timestamp", 0L).let { ts ->
            if (ts > 0L) SyncState.Success("Zsynchronizowano automatycznie", ts) else SyncState.Idle
        }
    )
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _autoSyncEnabled = MutableStateFlow(true)
    val autoSyncEnabled: StateFlow<Boolean> = _autoSyncEnabled.asStateFlow()

    private val _systemCalendarEnabled = MutableStateFlow(prefs.getBoolean("system_calendar_enabled", false))
    val systemCalendarEnabled: StateFlow<Boolean> = _systemCalendarEnabled.asStateFlow()

    private val _lastSyncTime = MutableStateFlow(prefs.getLong("last_sync_timestamp", 0L))
    val lastSyncTime: StateFlow<Long> = _lastSyncTime.asStateFlow()

    private val _userNickname = MutableStateFlow(loadInitialNickname())
    val userNickname: StateFlow<String> = _userNickname.asStateFlow()

    private fun loadInitialNickname(): String {
        val savedNick = prefs.getString("public_nickname", null)
        if (!savedNick.isNullOrBlank() && savedNick != "Widz WatchTime") {
            return savedNick
        }
        val googleName = prefs.getString("google_name", null)
        if (!googleName.isNullOrBlank()) return googleName
        val googleEmail = prefs.getString("google_email", null)
        if (!googleEmail.isNullOrBlank()) return deriveNicknameFromGoogleEmail(googleEmail)
        return "Widz WatchTime"
    }

    fun deriveNicknameFromGoogleEmail(email: String): String {
        val localPart = email.substringBefore("@").trim()
        if (localPart.isBlank()) return "Widz WatchTime"
        val words = localPart
            .split(".", "_", "-")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { word ->
                word.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
            }
        return words.joinToString(" ").ifBlank { localPart }
    }

    private val _friendCode = MutableStateFlow(loadOrGenerateFriendCode())
    val friendCode: StateFlow<String> = _friendCode.asStateFlow()

    private val _localFriends = MutableStateFlow<List<FriendProfileItem>>(loadLocalFriends())
    val localFriends: StateFlow<List<FriendProfileItem>> = _localFriends.asStateFlow()

    private val _excludedRecommendations = MutableStateFlow<List<ExcludedRecommendationItem>>(loadExcludedRecommendations())
    val excludedRecommendations: StateFlow<List<ExcludedRecommendationItem>> = _excludedRecommendations.asStateFlow()

    private val _excludedRecommendationIds = MutableStateFlow<Set<Long>>(
        _excludedRecommendations.value.map { it.id }.toSet()
    )
    val excludedRecommendationIds: StateFlow<Set<Long>> = _excludedRecommendationIds.asStateFlow()

    // Licznik odrzuconych (swipe w lewo / „Nie proponuj”) tytułów per gatunek (TMDB genre_id -> liczba odrzuceń)
    private val _dislikedGenreCounts = MutableStateFlow<Map<Int, Int>>(loadDislikedGenreCounts())
    val dislikedGenreCounts: StateFlow<Map<Int, Int>> = _dislikedGenreCounts.asStateFlow()

    private fun loadDislikedGenreCounts(): Map<Int, Int> {
        val json = prefs.getString("disliked_genre_counts_json", null)
        if (!json.isNullOrBlank()) {
            return try {
                val type = object : TypeToken<Map<Int, Int>>() {}.type
                gson.fromJson<Map<Int, Int>>(json, type) ?: emptyMap()
            } catch (_: Exception) {
                emptyMap()
            }
        }
        // Zbuduj na podstawie już zapisanych wykluczeń, jeśli mają genreIds (bezpieczne dla starszego JSON-a z Gson)
        val counts = mutableMapOf<Int, Int>()
        for (item in _excludedRecommendations.value) {
            for (gid in item.genreIds.orEmpty()) {
                counts[gid] = (counts[gid] ?: 0) + 1
            }
        }
        return counts
    }

    private fun persistDislikedGenres(map: Map<Int, Int>) {
        val cleaned = map.filterValues { it > 0 }
        _dislikedGenreCounts.value = cleaned
        prefs.edit().putString("disliked_genre_counts_json", gson.toJson(cleaned)).apply()
    }

    private fun loadExcludedRecommendations(): List<ExcludedRecommendationItem> {
        val json = prefs.getString("excluded_recommendations_json", null)
        if (!json.isNullOrBlank()) {
            return try {
                val type = object : TypeToken<List<ExcludedRecommendationItem>>() {}.type
                gson.fromJson<List<ExcludedRecommendationItem>>(json, type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        // Migracja ze starszego zapisu samych ID
        val rawIds = prefs.getStringSet("excluded_recommendation_ids", emptySet()) ?: emptySet()
        return rawIds.mapNotNull { it.toLongOrNull() }.map { id ->
            ExcludedRecommendationItem(id = id, title = "Tytuł #$id", mediaType = "tv")
        }
    }

    private fun persistExcluded(list: List<ExcludedRecommendationItem>) {
        _excludedRecommendations.value = list
        _excludedRecommendationIds.value = list.map { it.id }.toSet()
        prefs.edit()
            .putString("excluded_recommendations_json", gson.toJson(list))
            .putStringSet("excluded_recommendation_ids", list.map { it.id.toString() }.toSet())
            .apply()
    }

    fun excludeFromRecommendations(item: ExcludedRecommendationItem) {
        val alreadyExists = _excludedRecommendations.value.any { it.id == item.id }
        val normalizedItem = item.copy(genreIds = item.genreIds.orEmpty())
        val updated = listOf(normalizedItem) + _excludedRecommendations.value.filterNot { it.id == item.id }
        persistExcluded(updated)
        val gIds = normalizedItem.genreIds.orEmpty()
        if (!alreadyExists && gIds.isNotEmpty()) {
            val nextCounts = _dislikedGenreCounts.value.toMutableMap()
            for (gid in gIds.distinct()) {
                nextCounts[gid] = (nextCounts[gid] ?: 0) + 1
            }
            persistDislikedGenres(nextCounts)
        }
    }

    fun excludeFromRecommendations(mediaId: Long) {
        excludeFromRecommendations(ExcludedRecommendationItem(id = mediaId, title = "Tytuł #$mediaId"))
    }

    fun unexcludeFromRecommendations(mediaId: Long) {
        val removed = _excludedRecommendations.value.firstOrNull { it.id == mediaId }
        val updated = _excludedRecommendations.value.filterNot { it.id == mediaId }
        persistExcluded(updated)
        val gIds = removed?.genreIds.orEmpty()
        if (gIds.isNotEmpty()) {
            val nextCounts = _dislikedGenreCounts.value.toMutableMap()
            for (gid in gIds.distinct()) {
                val cur = nextCounts[gid] ?: 0
                if (cur > 1) nextCounts[gid] = cur - 1 else nextCounts.remove(gid)
            }
            persistDislikedGenres(nextCounts)
        }
    }

    fun clearExcludedRecommendations() {
        persistExcluded(emptyList())
        persistDislikedGenres(emptyMap())
    }

    fun getSkippedUpdateVersion(): String? = prefs.getString("skipped_update_version", null)

    fun setSkippedUpdateVersion(version: String?) {
        if (version.isNullOrBlank()) {
            prefs.edit().remove("skipped_update_version").apply()
        } else {
            prefs.edit().putString("skipped_update_version", version.trim()).apply()
        }
    }

    private fun loadOrGenerateFriendCode(): String {
        val existing = prefs.getString("my_friend_code", null)?.trim()
        if (!existing.isNullOrBlank()) {
            // Skróć stare kody z prefiksem WT- do krótkiej 5-6 znakowej formy
            val normalized = existing.removePrefix("WT-").uppercase(java.util.Locale.US)
            if (normalized.length in 5..8) {
                if (normalized != existing) {
                    prefs.edit().putString("my_friend_code", normalized).apply()
                }
                return normalized
            }
        }
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val generated = (1..6).map { chars.random() }.joinToString("")
        prefs.edit().putString("my_friend_code", generated).apply()
        return generated
    }

    /**
     * Przydziela unikatowy, krótki 6-znakowy kod użytkownika powiązany z adresem konta (np. Google).
     * Dzięki deterministycznemu skrótowi SHA-256 ten sam użytkownik ma zawsze ten sam kod nawet po reinstalacji!
     */
    fun assignUniqueCodeForAccount(accountEmail: String): String {
        val normalizedEmail = accountEmail.trim().lowercase(java.util.Locale.US)
        if (normalizedEmail.isBlank()) return _friendCode.value
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("watchtime_code:$normalizedEmail".toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(6)
        for (i in 0 until 6) {
            val idx = (digest[i].toInt() and 0xFF) % alphabet.length
            sb.append(alphabet[idx])
        }
        val code = sb.toString()
        prefs.edit().putString("my_friend_code", code).apply()
        _friendCode.value = code
        return code
    }

    companion object {
        // Domyślny znajomy twórcy aplikacji (Mikolajbacior / WT-ZZ6J2) widoczny u każdego użytkownika
        private const val FOUNDER_FRIEND_TOKEN =
            "WT1:H4sIAAAAAAAA_53UW5OaMBQA4L-S4VlbLguIbyp42fWCAqvS6UOAIEGSIEao7ux_L-6tM7adsh3ezpmcfDkn5EmIC4xoNGARErrC2m37vnYvCy2B4nBPIblGZ3jPMpgGMMSsqFOccZjNMD1xdBS6SsdQdLElVJCHCYqsHB_rYscBO1EudA3jTv3IzViJPzJSR3lLYLqbcETqWt-eBBwJXdm4k9W7lkBQhKF7zq8Icl1bb56zI0eFDXlSB7-SbaX7Z5QenIE9zApXTsf-wnJ801O-pPnuisU8ezkEvCCwOlGKii5wEwSckBVhAtwCw-z4fqp32wf5PfDceqVJnfqTm9CiQJGncIGDyspwjzhTOU3NocbMKL2hORwWYA2L4ytshY8IsBg4-3MFsz0qPoEz1Ca0H7HTY32LGLN5PyXZPDS303LqzDJ6-DvtbbBgMpmANlihEtHdi5Nfm4nryp9gKk2YWrWPWZlT3Tp0ou38AY5Ue6scZHbQGjBr5LWbdgIpZwTMEIUhamzUNb0J8aKfmHEhy2hZeap_Px7mpezlmSJi6YY4hkVxBjbj9WoAafTStjHM4nY_YywCdoHpJ3xSpwkvtnk2WEjnJadsOl5UD3x90aNAW428G961VUMc8wRYGSKo3quxRJSVTqM_IvB06pKSnMVEefRsUSolV8ZkN9bmf9D0CLzULwNwchyhoj2DFMiNUaraqD9wdCrnPQj903qzXS61uVzqJjrZGunf3rD_UxhNFIchqZJHj3nOJt0_rEgI1fPItDb9yW8vxS-F0nxAhiI2YSiXIFA3pphYvc4k74UeKaV7Y4VS5bYZfx7Pv0Hfn38C3HpbLHAGAAA="
    }

    private fun loadLocalFriends(): List<FriendProfileItem> {
        val json = prefs.getString("local_friends_json", null)
        val saved = if (!json.isNullOrBlank()) {
            try {
                val type = object : TypeToken<List<FriendProfileItem>>() {}.type
                gson.fromJson<List<FriendProfileItem>>(json, type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Każdy użytkownik zawsze ma w znajomych twórcę aplikacji (pomijając urządzenie samego twórcy)
        val founder = decodeFriendProfileToken(FOUNDER_FRIEND_TOKEN)
        val myCode = _friendCode.value
        val withFounder = if (founder != null && founder.friendCode != myCode && saved.none { it.friendCode == founder.friendCode }) {
            (saved + founder).sortedByDescending { it.totalMinutes }
        } else {
            saved
        }
        return withFounder
    }

    fun saveLocalFriend(friend: FriendProfileItem) {
        val updated = (_localFriends.value.filterNot { it.friendCode == friend.friendCode } + friend)
            .sortedByDescending { it.totalMinutes }
        _localFriends.value = updated
        prefs.edit().putString("local_friends_json", gson.toJson(updated)).apply()
    }

    fun removeLocalFriend(friendCode: String) {
        val updated = _localFriends.value.filterNot { it.friendCode == friendCode }
        _localFriends.value = updated
        prefs.edit().putString("local_friends_json", gson.toJson(updated)).apply()
    }

    /**
     * Koduje profil użytkownika w krótki, kompaktowy token WT2:... (bez nazw pól JSON, GZIP + Base64).
     * ~70% krótszy niż WT1:... – idealny do wklejenia na Messengerze/Facebooku. Zero serwera.
     */
    fun encodeFriendProfileToken(profile: FriendProfileItem): String {
        fun clean(s: String): String = s.replace("|", " ").replace(";", " ").replace("~", " ").trim()
        val itemsPart = profile.watchingItems.take(8).joinToString(";") { item ->
            val t = if (item.mediaType == "movie") "m" else "t"
            "$t${item.id}~${item.watchedCount}~${item.totalCount}~${clean(item.title).take(32)}"
        }
        val compact = listOf(
            clean(profile.friendCode),
            clean(profile.nickname).take(24),
            profile.totalMinutes.toString(),
            profile.watchedMoviesCount.toString(),
            profile.watchedEpisodesCount.toString(),
            itemsPart
        ).joinToString("|")

        val rawBytes = compact.toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(rawBytes) }
        val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
            .trimEnd('=')
        return "WT2:$encoded"
    }

    /**
     * Odczytuje zarówno krótkie tokeny WT2:..., jak i starsze tokeny WT1:...
     * nawet jeśli użytkownik wkleił całą wiadomość z Messengera lub Facebooka.
     */
    fun decodeFriendProfileToken(rawText: String): FriendProfileItem? {
        val text = rawText.trim()

        // Nowy krótki format WT2:...
        val wt2Match = Regex("WT2:[A-Za-z0-9_\\-+=]+").find(text)
        if (wt2Match != null) {
            return try {
                val payloadB64 = wt2Match.value.removePrefix("WT2:")
                val compressed = Base64.decode(payloadB64, Base64.URL_SAFE or Base64.NO_WRAP)
                val compact = GZIPInputStream(ByteArrayInputStream(compressed))
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val parts = compact.split("|")
                if (parts.size < 5) return null
                val items = parts.getOrNull(5).orEmpty()
                    .split(";")
                    .filter { it.isNotBlank() }
                    .mapNotNull { entry ->
                        val f = entry.split("~")
                        if (f.size < 4) return@mapNotNull null
                        val typeFlag = f[0].firstOrNull() ?: return@mapNotNull null
                        val id = f[0].drop(1).toLongOrNull() ?: return@mapNotNull null
                        pl.wsb.watchtime.data.remote.FriendWatchingItem(
                            id = id,
                            title = f[3],
                            mediaType = if (typeFlag == 'm') "movie" else "tv",
                            posterPath = null,
                            watchedCount = f[1].toIntOrNull() ?: 0,
                            totalCount = f[2].toIntOrNull() ?: 1
                        )
                    }
                FriendProfileItem(
                    friendCode = parts[0],
                    nickname = parts[1],
                    totalMinutes = parts[2].toIntOrNull() ?: 0,
                    watchedMoviesCount = parts[3].toIntOrNull() ?: 0,
                    watchedEpisodesCount = parts[4].toIntOrNull() ?: 0,
                    watchingItems = items
                )
            } catch (_: Exception) {
                null
            }
        }

        // Zgodność wsteczna ze starszym formatem WT1:...
        val match = Regex("WT1:[A-Za-z0-9_\\-+=]+").find(text) ?: return null
        val payloadB64 = match.value.removePrefix("WT1:")
        return try {
            val compressed = Base64.decode(payloadB64, Base64.URL_SAFE or Base64.NO_WRAP)
            val json = GZIPInputStream(ByteArrayInputStream(compressed))
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            gson.fromJson(json, FriendProfileItem::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun setUserNickname(nick: String) {
        val cleaned = nick.trim().ifBlank { "Widz WatchTime" }
        _userNickname.value = cleaned
        prefs.edit().putString("public_nickname", cleaned).apply()
    }

    fun isUserSignedIn(): Boolean = _currentUser.value != null

    fun setAutoSyncEnabled(enabled: Boolean) {
        _autoSyncEnabled.value = enabled
        prefs.edit().putBoolean("auto_sync_enabled", enabled).apply()
    }

    fun setSystemCalendarEnabled(enabled: Boolean) {
        _systemCalendarEnabled.value = enabled
        prefs.edit().putBoolean("system_calendar_enabled", enabled).apply()
    }

    fun onSignInSuccess(email: String, displayName: String, photoUrl: String? = null, idToken: String? = null) {
        val resolvedName = displayName.trim().ifBlank { deriveNicknameFromGoogleEmail(email) }
        val profile = GoogleUserProfile(email, resolvedName, photoUrl, idToken)
        _currentUser.value = profile
        // Automatycznie ustaw nick użytkownika na bazie nazwy konta Google
        _userNickname.value = resolvedName
        prefs.edit()
            .putString("google_email", email)
            .putString("google_name", resolvedName)
            .putString("google_photo", photoUrl)
            .putString("public_nickname", resolvedName)
            .apply()
    }

    fun connectFacebook(displayName: String) {
        val cleaned = displayName.trim().ifBlank { _userNickname.value }
        val now = System.currentTimeMillis()
        val fb = FacebookUserProfile(
            displayName = cleaned,
            connectedAt = now,
            lastSyncTime = now
        )
        _facebookUser.value = fb
        prefs.edit()
            .putString("fb_name", cleaned)
            .putLong("fb_connected_at", now)
            .putLong("fb_last_sync", now)
            .apply()
    }

    fun markFacebookSynced() {
        val current = _facebookUser.value ?: FacebookUserProfile(
            displayName = _userNickname.value,
            connectedAt = System.currentTimeMillis(),
            lastSyncTime = System.currentTimeMillis()
        )
        val now = System.currentTimeMillis()
        val updated = current.copy(
            displayName = _userNickname.value,
            lastSyncTime = now
        )
        _facebookUser.value = updated
        prefs.edit()
            .putString("fb_name", updated.displayName)
            .putLong("fb_connected_at", updated.connectedAt)
            .putLong("fb_last_sync", now)
            .apply()
    }

    fun disconnectFacebook() {
        _facebookUser.value = null
        prefs.edit()
            .remove("fb_name")
            .remove("fb_connected_at")
            .remove("fb_last_sync")
            .apply()
    }

    private fun loadSavedFacebookUser(): FacebookUserProfile? {
        val name = prefs.getString("fb_name", null) ?: return null
        val connectedAt = prefs.getLong("fb_connected_at", 0L)
        val lastSync = prefs.getLong("fb_last_sync", connectedAt)
        return FacebookUserProfile(name, connectedAt, lastSync)
    }

    fun simulateSignIn() {
        onSignInSuccess(
            email = "watchtime.sync@gmail.com",
            displayName = "Konto WatchTime"
        )
    }

    fun signOut() {
        _currentUser.value = null
        prefs.edit()
            .remove("google_email")
            .remove("google_name")
            .remove("google_photo")
            .apply()
    }

    private fun loadSavedUser(): GoogleUserProfile? {
        val email = prefs.getString("google_email", null) ?: return null
        val name = prefs.getString("google_name", "Użytkownik WatchTime") ?: "Użytkownik WatchTime"
        val photo = prefs.getString("google_photo", null)
        return GoogleUserProfile(email, name, photo, null)
    }

    private suspend fun buildPayload(): SyncPayload {
        val allMedia = database.mediaDao().getAllMediaDirect()
        val allRecords = database.watchRecordDao().getAllRecordsDirect()
        val allComments = database.commentDao().getAllCommentsDirect()

        return SyncPayload(
            version = 3,
            lastSyncTime = System.currentTimeMillis(),
            userEmail = _currentUser.value?.email ?: "auto-sync@watchtime.local",
            mediaItems = allMedia,
            watchRecords = allRecords,
            comments = allComments,
            excludedRecommendations = _excludedRecommendations.value,
            dislikedGenreCounts = _dislikedGenreCounts.value
        )
    }

    /**
     * Przeprowadza automatyczną synchronizację (Room <-> automatyczna kopia w chmurze Android Auto Backup).
     * Działa automatycznie w tle bez konieczności logowania czy podawania kluczy API.
     */
    suspend fun performSync(): Result<String> = withContext(Dispatchers.IO) {
        _syncState.value = SyncState.InProgress
        try {
            val payload = buildPayload()
            val jsonPayload = gson.toJson(payload)

            // Zapis w pliku objętym Android Auto Backup (automatyczna synchronizacja Google Drive AppData)
            val backupFile = File(context.filesDir, "watchtime_auto_sync.json")
            backupFile.writeText(jsonPayload, Charsets.UTF_8)
            runCatching { BackupManager(context).dataChanged() }

            // Zapis w chmurze dla połączonego konta Google (tylko własne seriale/filmy/postęp – zero danych znajomych!)
            val googleEmail = _currentUser.value?.email
            var cloudUploaded = false
            if (!googleEmail.isNullOrBlank() &&
                (payload.mediaItems.isNotEmpty() || payload.watchRecords.isNotEmpty())
            ) {
                runCatching {
                    val hash = hashGoogleEmail(googleEmail)
                    SupabaseClient.apiService?.upsertCloudBackup(
                        SupabaseCloudBackupDto(
                            accountHash = hash,
                            payloadJson = jsonPayload
                        )
                    )
                    cloudUploaded = true
                }
            }

            prefs.edit()
                .putString("last_cloud_backup_json", jsonPayload)
                .putLong("last_sync_timestamp", payload.lastSyncTime)
                .apply()

            _lastSyncTime.value = payload.lastSyncTime

            // Oznaczamy niesynchronizowane komentarze jako zsynchronizowane
            val unsynced = database.commentDao().getUnsyncedComments()
            for (comment in unsynced) {
                database.commentDao().markAsSynced(comment.id)
            }

            val cloudLabel = if (cloudUploaded) "w chmurze Google" else "automatycznie"
            val successMsg = "Zsynchronizowano $cloudLabel (${payload.mediaItems.count { it.inLibrary }} tytułów, ${payload.watchRecords.size} seansów)"
            _syncState.value = SyncState.Success(successMsg, payload.lastSyncTime)
            Result.success(successMsg)
        } catch (e: Exception) {
            val err = "Błąd synchronizacji: ${e.localizedMessage ?: "Nieznany błąd"}"
            _syncState.value = SyncState.Error(err)
            Result.failure(e)
        }
    }

    private fun hashGoogleEmail(email: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(email.trim().lowercase().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Pobiera i scala kopię zapasową powiązaną z kontem Google z chmury (po reinstalacji lub zmianie telefonu).
     * Zwraca liczbę przywróconych tytułów (0 jeśli konto nie ma jeszcze zapisanej kopii).
     */
    suspend fun restoreFromGoogleCloud(email: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val api = SupabaseClient.apiService
                ?: return@withContext Result.success(0)
            val hash = hashGoogleEmail(email)
            val rows = api.getCloudBackup("eq.$hash")
            val payloadJson = rows.firstOrNull()?.payloadJson
                ?: return@withContext Result.success(0)

            val payload = gson.fromJson(payloadJson, SyncPayload::class.java)
                ?: return@withContext Result.success(0)

            // Bezpieczne scalanie (nie usuwa istniejących lokalnych danych!)
            for (item in payload.mediaItems) {
                val existing = database.mediaDao().getMediaByIdDirect(item.id)
                if (existing == null) {
                    database.mediaDao().insertMedia(item)
                } else if (item.inLibrary && !existing.inLibrary) {
                    database.mediaDao().updateMedia(existing.copy(inLibrary = true))
                }
            }

            val existingRecords = database.watchRecordDao().getAllRecordsDirect()
            val existingKeys = existingRecords.map {
                "${it.mediaId}|${it.seasonNumber}|${it.episodeNumber}|${it.watchedAt}"
            }.toHashSet()
            val newRecords = payload.watchRecords.filter { rec ->
                "${rec.mediaId}|${rec.seasonNumber}|${rec.episodeNumber}|${rec.watchedAt}" !in existingKeys
            }.map { it.copy(id = 0) }
            if (newRecords.isNotEmpty()) {
                database.watchRecordDao().insertRecords(newRecords)
            }

            val existingComments = database.commentDao().getAllCommentsDirect()
            val existingCommentKeys = existingComments.map {
                "${it.mediaId}|${it.author}|${it.content}"
            }.toHashSet()
            for (comment in payload.comments) {
                val key = "${comment.mediaId}|${comment.author}|${comment.content}"
                if (key !in existingCommentKeys) {
                    database.commentDao().insertComment(comment.copy(id = 0))
                }
            }

            // Scal również odrzucone propozycje oraz preferencje kategorii, aby zachowały się między aktualizacjami!
            mergeExcludedFromPayload(payload)

            prefs.edit()
                .putString("last_cloud_backup_json", payloadJson)
                .putLong("last_sync_timestamp", payload.lastSyncTime)
                .apply()
            _lastSyncTime.value = payload.lastSyncTime

            Result.success(payload.mediaItems.count { it.inLibrary })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mergeExcludedFromPayload(payload: SyncPayload) {
        val restoredExcluded = payload.excludedRecommendations.orEmpty()
        if (restoredExcluded.isNotEmpty()) {
            val existingIds = _excludedRecommendations.value.map { it.id }.toSet()
            val merged = _excludedRecommendations.value + restoredExcluded.filter { it.id !in existingIds }
            persistExcluded(merged)
        }
        val restoredDislikes = payload.dislikedGenreCounts.orEmpty()
        if (restoredDislikes.isNotEmpty()) {
            val mergedDislikes = _dislikedGenreCounts.value.toMutableMap()
            for ((gid, cnt) in restoredDislikes) {
                mergedDislikes[gid] = maxOf(mergedDislikes[gid] ?: 0, cnt)
            }
            persistDislikedGenres(mergedDislikes)
        }
    }

    suspend fun syncWithCloud(): Result<String> = performSync()

    /**
     * Eksportuje pełną kopię zapasową JSON do wybranego miejsca (Google Drive / OneDrive / Telefon).
     */
    suspend fun exportBackupToUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val payload = buildPayload()
            val json = gson.toJson(payload)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(IllegalStateException("Nie udało się otworzyć pliku do zapisu."))

            prefs.edit().putLong("last_sync_timestamp", payload.lastSyncTime).apply()
            _lastSyncTime.value = payload.lastSyncTime
            val msg = "Kopia zapasowa zapisana pomyślnie (${payload.watchRecords.size} seansów)."
            _syncState.value = SyncState.Success(msg, payload.lastSyncTime)
            Result.success(msg)
        } catch (e: Exception) {
            val err = "Błąd zapisu kopii: ${e.localizedMessage ?: "Nieznany błąd"}"
            _syncState.value = SyncState.Error(err)
            Result.failure(e)
        }
    }

    /**
     * Przywraca pełną kopię zapasową JSON z Google Drive / OneDrive / pamięci telefonu.
     */
    suspend fun restoreBackupFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        _syncState.value = SyncState.InProgress
        try {
            val json = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: return@withContext Result.failure(IllegalStateException("Nie udało się odczytać pliku kopii."))

            val payload = gson.fromJson(json, SyncPayload::class.java)
                ?: return@withContext Result.failure(IllegalArgumentException("Nieprawidłowy format pliku kopii zapasowej."))

            if (payload.mediaItems.isNotEmpty()) {
                for (item in payload.mediaItems) {
                    val insertedId = database.mediaDao().insertMedia(item)
                    if (insertedId == -1L) {
                        database.mediaDao().updateMedia(item)
                    }
                }
            }
            if (payload.watchRecords.isNotEmpty()) {
                database.watchRecordDao().insertRecords(payload.watchRecords)
            }
            if (payload.comments.isNotEmpty()) {
                database.commentDao().insertComments(payload.comments)
            }
            mergeExcludedFromPayload(payload)

            val now = System.currentTimeMillis()
            prefs.edit().putLong("last_sync_timestamp", now).apply()
            _lastSyncTime.value = now
            val msg = "Przywrócono kopię (${payload.mediaItems.size} tytułów, ${payload.watchRecords.size} seansów)."
            _syncState.value = SyncState.Success(msg, now)
            Result.success(msg)
        } catch (e: Exception) {
            val err = "Błąd przywracania kopii: ${e.localizedMessage ?: "Nieznany błąd"}"
            _syncState.value = SyncState.Error(err)
            Result.failure(e)
        }
    }

    /**
     * Jeśli po reinstalacji lub aktualizacji lokalna baza Room jest pusta,
     * a Android Auto Backup zachował plik watchtime_auto_sync.json lub prefs,
     * automatycznie odtwarza zapisane seriale, seanse i komentarze użytkownika.
     */
    suspend fun restoreFromAutoBackupIfDbEmpty(): Boolean = withContext(Dispatchers.IO) {
        try {
            val existingMedia = database.mediaDao().getAllMediaDirect()
            if (existingMedia.isNotEmpty()) return@withContext false

            val backupFile = File(context.filesDir, "watchtime_auto_sync.json")
            val json = when {
                backupFile.exists() -> backupFile.readText(Charsets.UTF_8)
                else -> prefs.getString("last_cloud_backup_json", null)
            } ?: return@withContext false

            val payload = gson.fromJson(json, SyncPayload::class.java) ?: return@withContext false
            if (payload.mediaItems.isEmpty() && payload.watchRecords.isEmpty()) return@withContext false

            for (item in payload.mediaItems) {
                val insertedId = database.mediaDao().insertMedia(item)
                if (insertedId == -1L) {
                    database.mediaDao().updateMedia(item)
                }
            }
            if (payload.watchRecords.isNotEmpty()) {
                database.watchRecordDao().insertRecords(payload.watchRecords)
            }
            if (payload.comments.isNotEmpty()) {
                database.commentDao().insertComments(payload.comments)
            }
            mergeExcludedFromPayload(payload)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getLastSyncTime(): Long {
        return prefs.getLong("last_sync_timestamp", 0L)
    }
}
