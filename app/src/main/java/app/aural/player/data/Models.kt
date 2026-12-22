package app.aural.player.data

data class Work(
    val id: Int,
    val title: String,
    val sourceId: String? = null,
    val circleName: String? = null,
    val vas: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val duration: Int? = null,
    val hasSubtitle: Boolean = false,
    val rateAverage: Double? = null,
    val dlCount: Int? = null,
    val release: String? = null,
    val coverUrl: String? = null,
    val source: WorkSource = WorkSource.MAIN,
    val sourceKey: String? = null,
    val mediaUrl: String? = null,
    val localPath: String? = null
) {
    val displayId: String
        get() = sourceId?.takeIf { it.isNotBlank() }
            ?: if (id > 0) "RJ%08d".format(id) else sourceKey ?: "本地"
}

enum class WorkSource { MAIN, JASMR, ALIST, LOCAL }

data class TrackNode(
    val type: String,
    val title: String,
    val hash: String? = null,
    val mediaStreamUrl: String? = null,
    val duration: Double? = null,
    val children: List<TrackNode> = emptyList()
) {
    val isFolder: Boolean get() = type == "folder"
    val extension: String
        get() = title.substringAfterLast('.', "").lowercase()
    val isAudio: Boolean
        get() = type == "audio" || extension in AUDIO_EXT
    val isVideo: Boolean
        get() = type == "video" || extension in VIDEO_EXT
    val isSubtitle: Boolean
        get() = extension in SUB_EXT || title.lowercase().endsWith(".wav.vtt")
    val isImage: Boolean
        get() = type == "image" || extension in IMAGE_EXT

    fun flattenAudio(): List<TrackNode> =
        if (isFolder) children.flatMap { it.flattenAudio() } else if (isAudio) listOf(this) else emptyList()

    fun flattenVideos(): List<TrackNode> =
        if (isFolder) children.flatMap { it.flattenVideos() } else if (isVideo) listOf(this) else emptyList()

    fun flattenSubtitles(): List<TrackNode> =
        if (isFolder) children.flatMap { it.flattenSubtitles() } else if (isSubtitle) listOf(this) else emptyList()

    companion object {
        val AUDIO_EXT = setOf("mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma")
        val VIDEO_EXT = setOf("mp4", "m4v", "mov", "webm", "mkv")
        val SUB_EXT = setOf("lrc", "vtt", "srt", "txt")
        val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp")
    }
}

data class PlayableTrack(
    val id: String,
    val workId: Int,
    val workTitle: String,
    val title: String,
    val streamUrl: String,
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val source: WorkSource = WorkSource.MAIN,
    val headers: Map<String, String> = emptyMap(),
    val subtitleUrl: String? = null,
    val localSubtitlePath: String? = null
)

data class WorksPage(
    val works: List<Work>,
    val page: Int,
    val totalCount: Int
)

data class ListenSession(
    val workId: Int,
    val workTitle: String,
    val trackTitle: String,
    val startedAt: Long,
    val endedAt: Long,
    val listenSeconds: Double,
    val source: String
)

data class DspSettings(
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
