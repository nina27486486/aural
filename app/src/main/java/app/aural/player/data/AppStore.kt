package app.aural.player.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

class AppStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("aural", Context.MODE_PRIVATE)
    private val secure = EncryptedSharedPreferences.create(
        appContext,
        "aural_secure",
        MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var token: String?
        get() = secure.getString("token", null)
        set(value) { secure.edit().putString("token", value).apply() }

    var userName: String?
        get() = prefs.getString("userName", null)
        set(value) { prefs.edit().putString("userName", value).apply() }

    fun saveProgress(trackId: String, positionMs: Long) {
        prefs.edit().putLong("progress_$trackId", positionMs).apply()
        prefs.edit().putString("lastTrackId", trackId).apply()
    }

    fun progress(trackId: String): Long = prefs.getLong("progress_$trackId", 0L)

    fun lastTrackId(): String? = prefs.getString("lastTrackId", null)

    fun saveQueue(tracks: List<PlayableTrack>, index: Int) {
        val payload = QueueSnapshot(tracks.map { it.toStored() }, index)
        queueFile().writeText(AppJson.encodeToString(payload))
    }

    fun loadQueue(): Pair<List<PlayableTrack>, Int>? {
        val file = queueFile()
        if (!file.exists()) return null
        return runCatching {
            val snapshot = AppJson.decodeFromString<QueueSnapshot>(file.readText())
            snapshot.tracks.map { it.toTrack() } to snapshot.index
        }.getOrNull()
    }

    fun saveSessions(sessions: List<ListenSession>) {
        sessionsFile().writeText(AppJson.encodeToString(sessions.map { it.toStored() }))
    }

    fun loadSessions(): List<ListenSession> {
        val file = sessionsFile()
        if (!file.exists()) return emptyList()
        return runCatching {
            AppJson.decodeFromString<List<StoredSession>>(file.readText()).map { it.toSession() }
        }.getOrDefault(emptyList())
    }

    fun saveDsp(settings: DspSettings) {
        prefs.edit().putString("dsp", AppJson.encodeToString(settings.toStored())).apply()
    }

    fun loadDsp(): DspSettings {
        val raw = prefs.getString("dsp", null) ?: return DspSettings()
        return runCatching { AppJson.decodeFromString<StoredDsp>(raw).toSettings() }.getOrDefault(DspSettings())
    }

    fun subtitleDir(): File = File(appContext.filesDir, "subtitles").apply { mkdirs() }
    fun localDir(): File = File(appContext.filesDir, "local").apply { mkdirs() }

    fun saveSubtitleBindings(map: Map<String, String>) {
        prefs.edit().putString("subtitleBindings", AppJson.encodeToString(map)).apply()
    }

    fun loadSubtitleBindings(): Map<String, String> {
        val raw = prefs.getString("subtitleBindings", null) ?: return emptyMap()
        return runCatching { AppJson.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    private fun queueFile() = File(appContext.filesDir, "queue.json")
    private fun sessionsFile() = File(appContext.filesDir, "sessions.json")
}

@Serializable
private data class StoredTrack(
    val id: String,
    val workId: Int,
    val workTitle: String,
    val title: String,
    val streamUrl: String,
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val source: String = "MAIN",
    val headers: Map<String, String> = emptyMap(),
    val subtitleUrl: String? = null,
    val localSubtitlePath: String? = null
)

@Serializable
private data class QueueSnapshot(val tracks: List<StoredTrack>, val index: Int)

@Serializable
private data class StoredSession(
    val workId: Int,
    val workTitle: String,
    val trackTitle: String,
    val startedAt: Long,
    val endedAt: Long,
    val listenSeconds: Double,
    val source: String
)

@Serializable
private data class StoredDsp(
    val enabled: Boolean = false,
    val gainDb: Float = 0f,
    val balance: Float = 0f,
    val channelMode: Int = 0,
    val eqEnabled: Boolean = false,
    val eqDb: List<Float> = List(10) { 0f },
    val lowCut: Boolean = false,
    val limiter: Boolean = true,
    val crossfeed: Boolean = false
)

private fun PlayableTrack.toStored() = StoredTrack(
    id, workId, workTitle, title, streamUrl, coverUrl, durationMs, source.name, headers, subtitleUrl, localSubtitlePath
)

private fun StoredTrack.toTrack() = PlayableTrack(
    id, workId, workTitle, title, streamUrl, coverUrl, durationMs,
    runCatching { WorkSource.valueOf(source) }.getOrDefault(WorkSource.MAIN),
    headers, subtitleUrl, localSubtitlePath
)

private fun ListenSession.toStored() = StoredSession(
    workId, workTitle, trackTitle, startedAt, endedAt, listenSeconds, source
)

private fun StoredSession.toSession() = ListenSession(
    workId, workTitle, trackTitle, startedAt, endedAt, listenSeconds, source
)

private fun DspSettings.toStored() = StoredDsp(
    enabled, gainDb, balance, channelMode, eqEnabled, eqDb, lowCut, limiter, crossfeed
)

private fun StoredDsp.toSettings() = DspSettings(
    enabled, gainDb, balance, channelMode, eqEnabled, eqDb.ifEmpty { List(10) { 0f } }, lowCut, limiter, crossfeed
)
