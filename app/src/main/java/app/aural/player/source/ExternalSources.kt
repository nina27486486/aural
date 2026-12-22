package app.aural.player.source

import app.aural.player.data.AppJson
import app.aural.player.data.AsmrApi
import app.aural.player.data.PlayableTrack
import app.aural.player.data.TrackNode
import app.aural.player.data.Work
import app.aural.player.data.WorkSource
import app.aural.player.data.WorksPage
import app.aural.player.data.arr
import app.aural.player.data.bool
import app.aural.player.data.double
import app.aural.player.data.int
import app.aural.player.data.obj
import app.aural.player.data.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class JasmrSource {
    private val client = http()

    suspend fun list(page: Int, keyword: String = ""): WorksPage = withContext(Dispatchers.IO) {
        val search = if (keyword.isBlank()) "" else "&search=${URLEncoder.encode(keyword, "UTF-8")}"
        val url =
            "https://www.jasmr.net/api/v1/search?page=${page - 1}&limit=20&r18=true&r15=true&all=true&type=video&date=all&min=0&max=6000&tracks=false&exclude=&sort=dateDescending$search"
        val root = AppJson.parseToJsonElement(get(url, jasmrHeaders())).jsonObject
        val works = root["results"].arr()?.mapNotNull { it.obj()?.let(::parseItem) }.orEmpty()
        WorksPage(works, page, root.int("totalCount") ?: works.size)
    }

    suspend fun detail(work: Work): Pair<Work, List<TrackNode>> = withContext(Dispatchers.IO) {
        val key = work.sourceKey ?: work.sourceId ?: error("缺少作品标识")
        val query = if (key.startsWith("id:")) "id=${key.removePrefix("id:")}" else "code=$key"
        val obj = AppJson.parseToJsonElement(get("https://www.jasmr.net/api/v1/videos?$query", jasmrHeaders())).jsonObject
        val parsed = parseItem(obj) ?: error("无法解析 JASMR 详情")
        val media = parsed.mediaUrl ?: error("该作品暂无音频")
        val track = TrackNode("audio", parsed.title, hash = parsed.sourceKey, mediaStreamUrl = media, duration = parsed.duration?.toDouble())
        parsed to listOf(track)
    }

    fun playable(work: Work, track: TrackNode): PlayableTrack = PlayableTrack(
        id = "jasmr:${work.sourceKey}:${track.hash}",
        workId = work.id,
        workTitle = work.title,
        title = track.title,
        streamUrl = track.mediaStreamUrl ?: work.mediaUrl ?: error("缺少播放地址"),
        coverUrl = work.coverUrl,
        durationMs = ((track.duration ?: work.duration?.toDouble() ?: 0.0) * 1000).toLong(),
        source = WorkSource.JASMR,
        headers = mapOf("Referer" to "https://www.jasmr.net/zh/")
    )

    private fun parseItem(obj: JsonObject): Work? {
        val id = obj.int("id") ?: return null
        if (obj.bool("earlyAccessLocked") == true) return null
        val status = obj.str("status")
        if (status != null && status != "approved") return null
        val rj = obj.str("rjCode")
        val titleMap = obj["title"].obj()
        val title = titleMap?.str("chinese") ?: titleMap?.str("japanese") ?: titleMap?.str("english") ?: rj ?: "JASMR $id"
        val source = obj.str("source")?.let { if (it.startsWith("http")) it else "https://www.jasmr.net$it" }
        val cover = obj.str("thumbnail") ?: obj.str("image")
        val duration = parseDuration(obj.str("duration") ?: obj.double("duration")?.toInt()?.toString())
        return Work(
            id = id,
            title = title,
            sourceId = rj,
            duration = duration,
            coverUrl = cover?.let { if (it.startsWith("http")) it else "https://www.jasmr.net$it" },
            source = WorkSource.JASMR,
            sourceKey = rj ?: "id:$id",
            mediaUrl = source
        )
    }

    private fun parseDuration(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    private fun get(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).header("User-Agent", AsmrApi.UA).header("Accept", "application/json")
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("JASMR 请求失败（HTTP ${response.code}）")
            return text
        }
    }
}

data class AlistEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long
)

class AlistSource(
    val id: String,
    val displayName: String,
    private val baseUrl: String,
    private val extraHeaders: Map<String, String> = emptyMap()
) {
    private val client = http()

    suspend fun list(path: String): List<AlistEntry> = withContext(Dispatchers.IO) {
        val body = """{"path":${quote(path.ifBlank { "/" })},"password":"","page":1,"per_page":100,"refresh":false}"""
        val text = post("$baseUrl/api/fs/list", body)
        val root = AppJson.parseToJsonElement(text).jsonObject
        if ((root.int("code") ?: 0) != 200) error(root.str("message") ?: "$displayName 列表失败")
        val content = root["data"].obj()?.get("content").arr().orEmpty()
        content.mapNotNull { element ->
            val obj = element.obj() ?: return@mapNotNull null
            val name = obj.str("name") ?: return@mapNotNull null
            val parent = path.trimEnd('/')
            val childPath = if (parent.isBlank() || parent == "/") "/$name" else "$parent/$name"
            AlistEntry(name, childPath, obj.bool("is_dir") ?: false, obj.double("size")?.toLong() ?: 0L)
        }
    }

    suspend fun resolve(path: String): String = withContext(Dispatchers.IO) {
        val body = """{"path":${quote(path)},"password":""}"""
        val text = post("$baseUrl/api/fs/get", body)
        val root = AppJson.parseToJsonElement(text).jsonObject
        if ((root.int("code") ?: 0) != 200) error(root.str("message") ?: "$displayName 无法解析文件")
        val data = root["data"].obj() ?: error("缺少文件信息")
        val raw = data.str("raw_url")
        if (!raw.isNullOrBlank()) return@withContext raw
        val sign = data.str("sign")
        val encoded = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        if (!sign.isNullOrBlank()) "$baseUrl/d$encoded?sign=$sign" else "$baseUrl/p$encoded"
    }

    fun playable(entry: AlistEntry, url: String): PlayableTrack = PlayableTrack(
        id = "$id:${entry.path}",
        workId = entry.path.hashCode(),
        workTitle = displayName,
        title = entry.name,
        streamUrl = url,
        source = WorkSource.ALIST,
        headers = extraHeaders + mapOf("Referer" to "$baseUrl/")
    )

    private fun post(url: String, body: String): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", AsmrApi.UA)
            .header("Accept", "application/json")
            .post(body.toRequestBody(JSON))
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (text.contains("Just a moment") || text.contains("cf-challenge")) {
                error("$displayName 需要浏览器验证，当前网络被 Cloudflare 拦截")
            }
            if (!response.isSuccessful) error("$displayName 请求失败（HTTP ${response.code}）")
            return text
        }
    }
}

private fun jasmrHeaders() = mapOf("Referer" to "https://www.jasmr.net/zh/")

private fun http() = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

private val JSON = "application/json; charset=utf-8".toMediaType()

private fun quote(value: String): String = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val RAINY_ASMR = AlistSource(
    id = "rainy",
    displayName = "RainyASMR",
    baseUrl = "https://www.rainyasmr.com",
    extraHeaders = mapOf(
        "Origin" to "https://www.rainyasmr.com",
        "Referer" to "https://www.rainyasmr.com/"
    )
)

val ASMR_MOON = AlistSource(
    id = "moon",
    displayName = "ASMR Moon",
    baseUrl = "https://asmrmoon.com"
)
