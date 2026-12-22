package app.aural.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class AsmrApi(
    private val tokenProvider: () -> String? = { null }
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile
    var baseUrl: String = MIRRORS.first()
        private set

    suspend fun works(page: Int, order: String = "create_date", subtitleOnly: Boolean = false): WorksPage =
        withContext(Dispatchers.IO) {
            val query = "page=$page&pageSize=20&order=$order&sort=desc&subtitle=${if (subtitleOnly) 1 else 0}&includeTranslationWorks=true"
            parseWorksPage(get("/api/works?$query"), baseUrl, page)
        }

    suspend fun search(keyword: String, page: Int): WorksPage = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(keyword, Charsets.UTF_8.name()).replace("+", "%20")
        val query = "order=create_date&sort=desc&page=$page&pageSize=20&subtitle=0&includeTranslationWorks=true"
        parseWorksPage(get("/api/search/$encoded?$query"), baseUrl, page)
    }

    suspend fun work(id: Int): Work = withContext(Dispatchers.IO) {
        val obj = AppJson.parseToJsonElement(get("/api/work/$id")).jsonObject
        parseWork(obj, baseUrl)
    }

    suspend fun tracks(id: Int): List<TrackNode> = withContext(Dispatchers.IO) {
        AppJson.parseToJsonElement(get("/api/tracks/$id")).jsonArray.mapNotNull { it.obj()?.let(::parseTrack) }
    }

    suspend fun login(name: String, password: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val body = """{"name":${jsonString(name)},"password":${jsonString(password)}}"""
        val text = request("POST", "/api/auth/me", body, auth = false)
        val obj = AppJson.parseToJsonElement(text).jsonObject
        val token = obj.str("token") ?: error("登录响应缺少 token")
        val user = obj["user"].obj()?.str("name") ?: name
        token to user
    }

    suspend fun currentUser(): String? = withContext(Dispatchers.IO) {
        val token = tokenProvider() ?: return@withContext null
        runCatching {
            val obj = AppJson.parseToJsonElement(get("/api/auth/me", auth = true)).jsonObject
            obj["user"].obj()?.str("name") ?: obj.str("name")
        }.getOrNull().also { if (it == null && token.isBlank()) return@withContext null }
    }

    fun streamUrl(workId: Int, hash: String): String {
        val fileId = hash.substringAfter('/', hash)
        return "$baseUrl/api/media/stream/$workId/$fileId"
    }

    private fun get(path: String, auth: Boolean = false): String = request("GET", path, null, auth)

    private fun request(method: String, path: String, body: String?, auth: Boolean): String {
        var lastError: Exception? = null
        val candidates = listOf(baseUrl) + MIRRORS.filter { it != baseUrl }
        for (mirror in candidates) {
            try {
                val builder = Request.Builder()
                    .url(mirror + path)
                    .header("User-Agent", UA)
                    .header("Referer", "https://www.asmr.one/")
                    .header("Origin", "https://www.asmr.one")
                    .header("Accept", "application/json")
                if (auth) {
                    val token = tokenProvider()
                    if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
                }
                if (method == "POST") {
                    builder.post((body ?: "{}").toRequestBody(JSON))
                }
                client.newCall(builder.build()).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code == 401) error("未登录或登录已过期")
                    if (!response.isSuccessful) error("请求失败（HTTP ${response.code}）")
                    baseUrl = mirror
                    return text
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("网络请求失败")
    }

    companion object {
        val MIRRORS = listOf(
            "https://api.asmr.one",
            "https://api.asmr-200.com",
            "https://api.asmr-100.com",
            "https://api.asmr-300.com"
        )
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun jsonString(value: String): String =
            buildString {
                append('"')
                value.forEach { ch ->
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\n' -> append("\\n")
                        else -> append(ch)
                    }
                }
                append('"')
            }
    }
}

private fun JsonObject.obj(): JsonObject = this
