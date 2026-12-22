package app.aural.player.ui

import android.app.PictureInPictureParams
import android.net.Uri
import android.util.Rational
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.ui.PlayerView
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.aural.player.AuralApp
import app.aural.player.MainActivity
import app.aural.player.data.DspSettings
import app.aural.player.data.ListenSession
import app.aural.player.data.PlayableTrack
import app.aural.player.data.TrackNode
import app.aural.player.data.Work
import app.aural.player.data.WorkSource
import app.aural.player.dsp.DspAudioProcessor
import app.aural.player.player.PlayerHub
import app.aural.player.source.ASMR_MOON
import app.aural.player.source.AlistEntry
import app.aural.player.source.RAINY_ASMR
import app.aural.player.stats.ListeningStats
import app.aural.player.subtitle.SubtitleParser
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuralAppRoot(activity: MainActivity, controller: MediaController?) {
    val nav = rememberNavController()
    var tab by remember { mutableStateOf("home") }
    val app = LocalContext.current.applicationContext as AuralApp
    var nowPlaying by remember { mutableStateOf<PlayableTrack?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var sessionStartedAt by remember { mutableLongStateOf(0L) }
    var sessionTrackId by remember { mutableStateOf<String?>(null) }
    var sessionAccumMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                nowPlaying = PlayerHub.queue.find { it.id == mediaItem?.mediaId }
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    LaunchedEffect(controller) {
        while (true) {
            controller?.let {
                position = it.currentPosition
                duration = it.duration.coerceAtLeast(0L)
                playing = it.isPlaying
                nowPlaying = PlayerHub.queue.find { track -> track.id == it.currentMediaItem?.mediaId } ?: nowPlaying
                val track = nowPlaying
                if (track != null && it.currentPosition > 0) {
                    app.store.saveProgress(track.id, it.currentPosition)
                }
                if (track != null && it.isPlaying) {
                    if (sessionTrackId != track.id) {
                        sessionTrackId = track.id
                        sessionStartedAt = System.currentTimeMillis()
                        sessionAccumMs = 0L
                    } else {
                        sessionAccumMs += 500
                    }
                } else if (sessionTrackId != null && sessionAccumMs >= 1000) {
                    val finished = PlayerHub.queue.find { item -> item.id == sessionTrackId }
                    if (finished != null) {
                        val sessions = app.store.loadSessions() + ListenSession(
                            finished.workId,
                            finished.workTitle,
                            finished.title,
                            sessionStartedAt,
                            System.currentTimeMillis(),
                            sessionAccumMs / 1000.0,
                            finished.source.name
                        )
                        app.store.saveSessions(sessions)
                    }
                    sessionTrackId = null
                    sessionAccumMs = 0L
                }
            }
            delay(500)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Aural 测试版") }) },
        bottomBar = {
            Column {
                nowPlaying?.let { track ->
                    MiniPlayer(
                        track = track,
                        playing = playing,
                        position = position,
                        duration = duration,
                        onToggle = { if (controller?.isPlaying == true) controller.pause() else controller?.play() },
                        onOpen = { nav.navigate("player") }
                    )
                }
                NavigationBar {
                    NavigationBarItem(tab == "home", { tab = "home"; nav.navigate("home") { launchSingleTop = true } }, { Icon(Icons.Default.Home, null) }, label = { Text("首页") })
                    NavigationBarItem(tab == "search", { tab = "search"; nav.navigate("search") { launchSingleTop = true } }, { Icon(Icons.Default.Search, null) }, label = { Text("搜索") })
                    NavigationBarItem(tab == "library", { tab = "library"; nav.navigate("library") { launchSingleTop = true } }, { Icon(Icons.Default.LibraryMusic, null) }, label = { Text("资料库") })
                    NavigationBarItem(tab == "settings", { tab = "settings"; nav.navigate("settings") { launchSingleTop = true } }, { Icon(Icons.Default.Settings, null) }, label = { Text("设置") })
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") { HomeScreen(onOpen = { nav.navigate("work/${it.source.name}/${it.id}/${Uri.encode(it.sourceKey ?: "")}") }) }
            composable("search") { SearchScreen(onOpen = { nav.navigate("work/${it.source.name}/${it.id}/${Uri.encode(it.sourceKey ?: "")}") }) }
            composable("library") { LibraryScreen(onOpenLocal = { nav.navigate("local/${Uri.encode(it.localPath ?: "")}") }, onStats = { nav.navigate("stats") }, onSources = { nav.navigate("sources") }) }
            composable("settings") { SettingsScreen() }
            composable("stats") { StatsScreen() }
            composable("sources") { SourcesScreen(onPlay = { tracks, index -> playTracks(app, tracks, index) }) }
            composable("player") {
                FullPlayerScreen(
                    controller = controller,
                    track = nowPlaying,
                    position = position,
                    duration = duration,
                    playing = playing
                )
            }
            composable(
                "work/{source}/{id}/{key}",
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType },
                    navArgument("id") { type = NavType.IntType },
                    navArgument("key") { type = NavType.StringType }
                )
            ) { entry ->
                val source = WorkSource.valueOf(entry.arguments?.getString("source") ?: "MAIN")
                val id = entry.arguments?.getInt("id") ?: 0
                val key = Uri.decode(entry.arguments?.getString("key").orEmpty())
                WorkDetailScreen(
                    source = source,
                    id = id,
                    sourceKey = key,
                    onPlay = { tracks, index -> playTracks(app, tracks, index) },
                    onVideo = { url, title -> nav.navigate("video/${Uri.encode(url)}/${Uri.encode(title)}") }
                )
            }
            composable("local/{path}") { entry ->
                val path = Uri.decode(entry.arguments?.getString("path").orEmpty())
                LocalDetailScreen(path) { tracks, index -> playTracks(app, tracks, index) }
            }
            composable(
                "video/{url}/{title}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType }
                )
            ) { entry ->
                VideoScreen(
                    activity = activity,
                    url = Uri.decode(entry.arguments?.getString("url").orEmpty()),
                    title = Uri.decode(entry.arguments?.getString("title").orEmpty())
                )
            }
        }
    }
}

private fun playTracks(app: AuralApp, tracks: List<PlayableTrack>, index: Int) {
    val service = PlayerHub.service ?: return
    val start = tracks.getOrNull(index)?.let { app.store.progress(it.id) } ?: 0L
    service.playQueue(tracks, index, start)
}

@Composable
private fun HomeScreen(onOpen: (Work) -> Unit) {
    val app = LocalContext.current.applicationContext as AuralApp
    var works by remember { mutableStateOf<List<Work>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var page by remember { mutableIntStateOf(1) }
    LaunchedEffect(page) {
        loading = true
        error = null
        runCatching { app.api.works(page) }
            .onSuccess { works = it.works }
            .onFailure { error = it.message }
        loading = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { if (page > 1) page-- }, enabled = page > 1) { Text("上一页") }
            Text("第 $page 页", modifier = Modifier.align(Alignment.CenterVertically))
            Button(onClick = { page++ }) { Text("下一页") }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Text(error ?: "", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
            else -> WorkGrid(works, onOpen)
        }
    }
}

@Composable
private fun SearchScreen(onOpen: (Work) -> Unit) {
    val app = LocalContext.current.applicationContext as AuralApp
    var keyword by remember { mutableStateOf("") }
    var works by remember { mutableStateOf<List<Work>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(keyword, { keyword = it }, modifier = Modifier.fillMaxWidth(), label = { Text("关键词或 RJ 号") })
        Button(onClick = {
            scope.launch {
                error = null
                runCatching { app.api.search(keyword.trim(), 1) }
                    .onSuccess { works = it.works }
                    .onFailure { error = it.message }
            }
        }, modifier = Modifier.padding(top = 8.dp)) { Text("搜索主站") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        WorkGrid(works, onOpen)
    }
}

@Composable
private fun WorkGrid(works: List<Work>, onOpen: (Work) -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(works, key = { "${it.source}-${it.id}-${it.sourceKey}" }) { work ->
            Column(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).clickable { onOpen(work) }.padding(8.dp)) {
                AsyncImage(work.coverUrl, work.title, Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                Text(work.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(work.displayId, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun WorkDetailScreen(
    source: WorkSource,
    id: Int,
    sourceKey: String,
    onPlay: (List<PlayableTrack>, Int) -> Unit,
    onVideo: (String, String) -> Unit
) {
    val app = LocalContext.current.applicationContext as AuralApp
    var work by remember { mutableStateOf<Work?>(null) }
    var tracks by remember { mutableStateOf<List<TrackNode>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(source, id, sourceKey) {
        runCatching {
            if (source == WorkSource.JASMR) {
                val seed = Work(id, sourceKey, sourceId = sourceKey, source = WorkSource.JASMR, sourceKey = sourceKey)
                app.jasmr.detail(seed)
            } else {
                app.api.work(id) to app.api.tracks(id)
            }
        }.onSuccess {
            work = it.first
            tracks = it.second
        }.onFailure { error = it.message }
    }
    val current = work
    if (error != null) {
        Text(error ?: "", Modifier.padding(16.dp))
        return
    }
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val audio = tracks.flatMap { it.flattenAudio() }
    val videos = tracks.flatMap { it.flattenVideos() }
    val subs = tracks.flatMap { it.flattenSubtitles() }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            AsyncImage(current.coverUrl, current.title, Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            Text(current.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
            Text("${current.displayId}  ${current.circleName.orEmpty()}")
            if (current.vas.isNotEmpty()) Text("声优：${current.vas.joinToString()}")
            Button(onClick = {
                val playable = audio.map { node -> toPlayable(app, current, node, subs) }
                if (playable.isNotEmpty()) onPlay(playable, 0)
            }, enabled = audio.isNotEmpty(), modifier = Modifier.padding(top = 8.dp)) { Text("播放全部音轨") }
        }
        items(audio) { node ->
            Text(node.title, Modifier.fillMaxWidth().clickable {
                val playable = audio.map { toPlayable(app, current, it, subs) }
                onPlay(playable, audio.indexOf(node).coerceAtLeast(0))
            }.padding(vertical = 8.dp))
        }
        items(videos) { node ->
            Text("视频：${node.title}", Modifier.fillMaxWidth().clickable {
                val url = node.mediaStreamUrl ?: app.api.streamUrl(current.id, node.hash ?: return@clickable)
                onVideo(url, node.title)
            }.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun toPlayable(app: AuralApp, work: Work, node: TrackNode, subs: List<TrackNode>): PlayableTrack {
    if (work.source == WorkSource.JASMR) return app.jasmr.playable(work, node)
    val url = node.mediaStreamUrl ?: app.api.streamUrl(work.id, node.hash ?: "")
    val matched = subs.firstOrNull { sub ->
        val stem = node.title.substringBeforeLast('.')
        sub.title.contains(stem) || stem.contains(sub.title.substringBeforeLast('.'))
    }
    val subUrl = matched?.mediaStreamUrl ?: matched?.hash?.let { app.api.streamUrl(work.id, it) }
    val bound = app.store.loadSubtitleBindings()[node.hash ?: node.title]
    return PlayableTrack(
        id = node.hash ?: "${work.id}-${node.title}",
        workId = work.id,
        workTitle = work.title,
        title = node.title,
        streamUrl = url,
        coverUrl = work.coverUrl,
        durationMs = ((node.duration ?: 0.0) * 1000).toLong(),
        source = work.source,
        subtitleUrl = subUrl,
        localSubtitlePath = bound
    )
}

@Composable
private fun MiniPlayer(track: PlayableTrack, playing: Boolean, position: Long, duration: Long, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${formatMs(position)} / ${formatMs(duration)}", style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = onToggle) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null) }
    }
}

@Composable
private fun FullPlayerScreen(controller: MediaController?, track: PlayableTrack?, position: Long, duration: Long, playing: Boolean) {
    val app = LocalContext.current.applicationContext as AuralApp
    var cuesText by remember { mutableStateOf("") }
    var slider by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(track?.id, position) {
        val current = track ?: return@LaunchedEffect
        val raw = loadSubtitleText(app, current)
        val cues = if (raw.isBlank()) emptyList() else SubtitleParser.parse(raw, current.localSubtitlePath ?: current.subtitleUrl ?: "")
        cuesText = SubtitleParser.cueAt(cues, position)?.text.orEmpty()
        if (duration > 0) slider = position.toFloat() / duration.toFloat()
    }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(track?.coverUrl, track?.title, Modifier.size(240.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
        Text(track?.title ?: "未在播放", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Text(track?.workTitle.orEmpty())
        Text(cuesText, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
        Slider(slider, {
            slider = it
            if (duration > 0) controller?.seekTo((it * duration).toLong())
        })
        Row {
            IconButton(onClick = { controller?.seekToPreviousMediaItem() }) { Text("上一首") }
            IconButton(onClick = { if (playing) controller?.pause() else controller?.play() }) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null)
            }
            IconButton(onClick = { controller?.seekToNextMediaItem() }) { Text("下一首") }
        }
        var speed by remember { mutableFloatStateOf(1f) }
        Text("倍速 ${"%.1f".format(speed)}")
        Slider(speed, {
            speed = it
            controller?.setPlaybackSpeed(it)
        }, valueRange = 0.5f..2f)
    }
}

private suspend fun loadSubtitleText(app: AuralApp, track: PlayableTrack): String = withContext(Dispatchers.IO) {
    track.localSubtitlePath?.let { path ->
        val file = File(path)
        if (file.exists()) return@withContext file.readText()
    }
    val url = track.subtitleUrl ?: return@withContext ""
    runCatching {
        OkHttpClient().newCall(
            Request.Builder().url(url).header("Referer", "https://www.asmr.one/").header("User-Agent", app.api.let { "Mozilla/5.0" }).build()
        ).execute().use { it.body?.string().orEmpty() }
    }.getOrDefault("")
}

@Composable
private fun LibraryScreen(onOpenLocal: (Work) -> Unit, onStats: () -> Unit, onSources: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as AuralApp
    var works by remember { mutableStateOf(app.importer.listLocalWorks()) }
    var message by remember { mutableStateOf("") }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            runCatching { app.importer.importUris(uris) }
                .onSuccess { works = app.importer.listLocalWorks(); message = "已导入 ${it.title}" }
                .onFailure { message = it.message ?: "导入失败" }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { app.importer.importTree(uri) }
                .onSuccess { works = app.importer.listLocalWorks(); message = "已导入文件夹" }
                .onFailure { message = it.message ?: "导入失败" }
        }
    }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val count = app.importer.importSubtitles(uris)
            message = "已导入 $count 个字幕文件"
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { filePicker.launch(arrayOf("audio/*", "video/*", "application/zip", "application/x-7z-compressed")) }) { Text("导入音频或压缩包") }
        Button(onClick = { folderPicker.launch(null) }) { Text("导入文件夹") }
        Button(onClick = { subtitlePicker.launch(arrayOf("text/*", "application/zip", "*/*")) }) { Text("导入字幕") }
        Button(onClick = onSources) { Text("外部音源") }
        Button(onClick = onStats) { Text("收听统计") }
        if (message.isNotBlank()) Text(message)
        LazyColumn {
            items(works) { work ->
                Text(work.title, Modifier.fillMaxWidth().clickable { onOpenLocal(work) }.padding(vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun LocalDetailScreen(path: String, onPlay: (List<PlayableTrack>, Int) -> Unit) {
    val app = LocalContext.current.applicationContext as AuralApp
    val work = Work(path.hashCode(), File(path).name, source = WorkSource.LOCAL, localPath = path)
    val tracks = app.importer.tracksFor(work)
    val playable = tracks.filter { it.isAudio }.map {
        PlayableTrack(it.hash ?: it.title, work.id, work.title, it.title, it.mediaStreamUrl ?: "", source = WorkSource.LOCAL)
    }
    LazyColumn(Modifier.padding(16.dp)) {
        item { Button(onClick = { if (playable.isNotEmpty()) onPlay(playable, 0) }) { Text("播放全部") } }
        items(playable) { track ->
            Text(track.title, Modifier.fillMaxWidth().clickable { onPlay(playable, playable.indexOf(track)) }.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun SourcesScreen(onPlay: (List<PlayableTrack>, Int) -> Unit) {
    val app = LocalContext.current.applicationContext as AuralApp
    var tab by remember { mutableStateOf("jasmr") }
    var works by remember { mutableStateOf<List<Work>>(emptyList()) }
    var entries by remember { mutableStateOf<List<AlistEntry>>(emptyList()) }
    var path by remember { mutableStateOf("/") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == "jasmr", { tab = "jasmr" }, { Text("JASMR") })
            FilterChip(tab == "rainy", { tab = "rainy"; path = "/" }, { Text("RainyASMR") })
            FilterChip(tab == "moon", { tab = "moon"; path = "/" }, { Text("ASMR Moon") })
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        LaunchedEffect(tab, path) {
            error = null
            runCatching {
                when (tab) {
                    "jasmr" -> works = app.jasmr.list(1).works
                    "rainy" -> entries = RAINY_ASMR.list(path)
                    else -> entries = ASMR_MOON.list(path)
                }
            }.onFailure { error = it.message }
        }
        if (tab == "jasmr") {
            LazyColumn {
                items(works) { work ->
                    Text(work.title, Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            runCatching { app.jasmr.detail(work) }
                                .onSuccess { (detail, nodes) ->
                                    val playable = nodes.map { app.jasmr.playable(detail, it) }
                                    onPlay(playable, 0)
                                }
                                .onFailure { error = it.message }
                        }
                    }.padding(vertical = 8.dp))
                }
            }
        } else {
            val source = if (tab == "rainy") RAINY_ASMR else ASMR_MOON
            TextButton(onClick = { path = path.substringBeforeLast('/', "/").ifBlank { "/" } }) { Text("返回上级  $path") }
            LazyColumn {
                items(entries) { entry ->
                    Text(if (entry.isDir) "📁 ${entry.name}" else entry.name, Modifier.fillMaxWidth().clickable {
                        if (entry.isDir) path = entry.path
                        else scope.launch {
                            runCatching { source.resolve(entry.path) }
                                .onSuccess { url -> onPlay(listOf(source.playable(entry, url)), 0) }
                                .onFailure { error = it.message }
                        }
                    }.padding(vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun StatsScreen() {
    val app = LocalContext.current.applicationContext as AuralApp
    val sessions = remember { app.store.loadSessions() }
    val days = ListeningStats.byDay(sessions)
    val year = LocalDate.now().year
    val heat = ListeningStats.heatmap(sessions, year)
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("累计有效收听 ${"%.1f".format(ListeningStats.totalSeconds(sessions) / 60.0)} 分钟")
        Text("统计门槛：单次满 120 秒", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Text("$year 热力图")
        val start = LocalDate.of(year, 1, 1)
        Column {
            for (week in 0 until 53) {
                Row {
                    for (dow in 0 until 7) {
                        val day = start.plusDays((week * 7 + dow).toLong())
                        val level = if (day.year == year) heat[day.toString()] ?: 0 else 0
                        val color = when (level) {
                            1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            3 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            4 -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surface
                        }
                        Box(Modifier.padding(1.dp).size(10.dp).background(color, RoundedCornerShape(2.dp)))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        days.takeLast(14).forEach { Text("${it.day}  ${"%.1f".format(it.seconds / 60)} 分钟  ${it.tracks} 轨") }
    }
}

@Composable
private fun SettingsScreen() {
    val app = LocalContext.current.applicationContext as AuralApp
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf(app.store.userName?.let { "已登录 $it" } ?: "未登录") }
    var dsp by remember { mutableStateOf(app.store.loadDsp()) }
    val scope = rememberCoroutineScope()
    val bindings = remember { mutableStateOf(app.store.loadSubtitleBindings()) }
    val subtitles = remember { app.importer.subtitleFiles() }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("账号", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(name, { name = it }, label = { Text("用户名") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("密码") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            scope.launch {
                runCatching { app.api.login(name.trim(), password) }
                    .onSuccess {
                        app.store.token = it.first
                        app.store.userName = it.second
                        message = "已登录 ${it.second}"
                    }
                    .onFailure { message = it.message ?: "登录失败" }
            }
        }) { Text("登录") }
        Text(message)
        Text("音效", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("启用 DSP", Modifier.weight(1f))
            Switch(dsp.enabled, { dsp = dsp.copy(enabled = it); persistDsp(app, dsp) })
        }
        Text("增益 ${"%.1f".format(dsp.gainDb)} dB")
        Slider(dsp.gainDb, { dsp = dsp.copy(gainDb = it); persistDsp(app, dsp) }, valueRange = -12f..12f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("EQ", Modifier.weight(1f)); Switch(dsp.eqEnabled, { dsp = dsp.copy(eqEnabled = it); persistDsp(app, dsp) })
        }
        DspAudioProcessor.EQ_FREQS.forEachIndexed { index, freq ->
            Text("${freq.toInt()} Hz  ${"%.1f".format(dsp.eqDb.getOrElse(index) { 0f })}")
            Slider(dsp.eqDb.getOrElse(index) { 0f }, {
                val next = dsp.eqDb.toMutableList()
                if (index < next.size) next[index] = it
                dsp = dsp.copy(eqDb = next, eqEnabled = true)
                persistDsp(app, dsp)
            }, valueRange = -12f..12f)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("低切", Modifier.weight(1f)); Switch(dsp.lowCut, { dsp = dsp.copy(lowCut = it); persistDsp(app, dsp) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("限制器", Modifier.weight(1f)); Switch(dsp.limiter, { dsp = dsp.copy(limiter = it); persistDsp(app, dsp) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("交叉馈送", Modifier.weight(1f)); Switch(dsp.crossfeed, { dsp = dsp.copy(crossfeed = it); persistDsp(app, dsp) })
        }
        Text("声道模式 ${dsp.channelMode}（0正常 1交换 2左 3右 4单声道）")
        Slider(dsp.channelMode.toFloat(), { dsp = dsp.copy(channelMode = it.toInt()); persistDsp(app, dsp) }, valueRange = 0f..4f, steps = 3)
        Text("字幕库", style = MaterialTheme.typography.titleMedium)
        subtitles.forEach { file ->
            Text(file.name, Modifier.clickable {
                val key = app.store.lastTrackId() ?: return@clickable
                val next = bindings.value + (key to file.absolutePath)
                bindings.value = next
                app.store.saveSubtitleBindings(next)
                message = "已将 ${file.name} 绑定到当前音轨"
            }.padding(vertical = 4.dp))
        }
    }
}

private fun persistDsp(app: AuralApp, settings: DspSettings) {
    app.store.saveDsp(settings)
    PlayerHub.service?.dsp?.settings = settings
}

@Composable
private fun VideoScreen(activity: MainActivity, url: String, title: String) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize()) {
        Text(title, Modifier.padding(12.dp))
        AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = Modifier.fillMaxWidth().weight(1f))
        Button(onClick = {
            activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }, modifier = Modifier.padding(12.dp)) { Text("画中画") }
    }
}

private fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

@Suppress("unused")
private fun rememberSession(track: PlayableTrack, startedAt: Long, endedAt: Long) = ListenSession(
    track.workId, track.workTitle, track.title, startedAt, endedAt, ((endedAt - startedAt) / 1000.0), track.source.name
)
