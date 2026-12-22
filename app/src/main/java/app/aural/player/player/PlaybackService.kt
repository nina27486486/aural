package app.aural.player.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.aural.player.AuralApp
import app.aural.player.MainActivity
import app.aural.player.data.PlayableTrack
import app.aural.player.dsp.DspAudioProcessor
import okhttp3.OkHttpClient

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    lateinit var player: ExoPlayer
        private set
    val dsp = DspAudioProcessor()

    override fun onCreate() {
        super.onCreate()
        val app = application as AuralApp
        dsp.settings = app.store.loadDsp()
        val httpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val track = PlayerHub.queue.find { it.streamUrl == request.url.toString() }
                val builder = request.newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
                    )
                if (track != null) {
                    track.headers.forEach { (key, value) -> builder.header(key, value) }
                } else if (request.url.host.contains("asmr.one") || request.url.host.contains("kiko-play")) {
                    builder.header("Referer", "https://www.asmr.one/")
                    builder.header("Origin", "https://www.asmr.one")
                }
                chain.proceed(builder.build())
            }
            .build()
        val httpFactory = OkHttpDataSource.Factory(httpClient)
            .setUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
            )
        val mediaFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(
                androidx.media3.datasource.DefaultDataSource.Factory(this, httpFactory)
            )
        player = ExoPlayer.Builder(this, DspRenderersFactory(this, dsp))
            .setMediaSourceFactory(mediaFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                PlayerHub.lastError = error.message
            }
        })
        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .build()
        PlayerHub.service = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        PlayerHub.service = null
        session?.release()
        player.release()
        super.onDestroy()
    }

    fun playQueue(tracks: List<PlayableTrack>, index: Int, startMs: Long) {
        val items = tracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(track.streamUrl)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.workTitle)
                        .setArtworkUri(track.coverUrl?.let(android.net.Uri::parse))
                        .build()
                )
                .build()
        }
        player.setMediaItems(items, index.coerceIn(0, (items.size - 1).coerceAtLeast(0)), startMs)
        player.prepare()
        player.play()
        PlayerHub.queue = tracks
        (application as AuralApp).store.saveQueue(tracks, index)
    }
}

private class DspRenderersFactory(
    context: android.content.Context,
    private val processor: DspAudioProcessor
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: android.content.Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(processor))
            .build()
    }
}

object PlayerHub {
    @Volatile var service: PlaybackService? = null
    @Volatile var queue: List<PlayableTrack> = emptyList()
    @Volatile var lastError: String? = null
}

@Suppress("unused")
private fun keepHttpFactoryType(factory: DefaultHttpDataSource.Factory) = factory
