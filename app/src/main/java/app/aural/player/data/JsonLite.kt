package app.aural.player.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

val AppJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonElement?.arr(): JsonArray? = this as? JsonArray

fun JsonObject.str(key: String): String? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    return value.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}

fun JsonObject.int(key: String): Int? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val primitive = value as? JsonPrimitive ?: return null
    return primitive.intOrNull ?: primitive.doubleOrNull?.toInt() ?: primitive.contentOrNull?.toIntOrNull()
}

fun JsonObject.double(key: String): Double? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val primitive = value as? JsonPrimitive ?: return null
    return primitive.doubleOrNull ?: primitive.contentOrNull?.toDoubleOrNull()
}

fun JsonObject.bool(key: String): Boolean? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val primitive = value as? JsonPrimitive ?: return null
    return primitive.booleanOrNull ?: when (primitive.contentOrNull?.lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }
}

fun parseWork(obj: JsonObject, coverBase: String): Work {
    val id = obj.int("id") ?: 0
    val circle = obj["circle"].obj()?.str("name") ?: obj.str("name")
    val vas = obj["vas"].arr()?.mapNotNull { it.obj()?.str("name") }.orEmpty()
    val tagsElement = obj["tags"]
    val tags = when (tagsElement) {
        is JsonArray -> tagsElement.mapNotNull { it.obj()?.str("name") ?: it.jsonPrimitive.contentOrNull }
        is JsonObject -> tagsElement["tags"].arr()?.mapNotNull { it.obj()?.str("name") }.orEmpty()
        else -> emptyList()
    }
    return Work(
        id = id,
        title = obj.str("title") ?: "未命名作品",
        sourceId = obj.str("source_id"),
        circleName = circle,
        vas = vas,
        tags = tags,
        duration = obj.int("duration"),
        hasSubtitle = obj.bool("has_subtitle") ?: false,
        rateAverage = obj.double("rate_average_2dp"),
        dlCount = obj.int("dl_count"),
        release = obj.str("release"),
        coverUrl = if (id > 0) "$coverBase/api/cover/$id?type=240x240" else null
    )
}

fun parseTrack(obj: JsonObject): TrackNode {
    val children = obj["children"].arr()?.mapNotNull { it.obj()?.let(::parseTrack) }.orEmpty()
    return TrackNode(
        type = obj.str("type") ?: "other",
        title = obj.str("title") ?: "",
        hash = obj.str("hash"),
        mediaStreamUrl = obj.str("mediaStreamUrl"),
        duration = obj.double("duration"),
        children = children
    )
}

fun parseWorksPage(text: String, coverBase: String, page: Int): WorksPage {
    val root = AppJson.parseToJsonElement(text).jsonObject
    val works = root["works"].arr()?.mapNotNull { it.obj()?.let { obj -> parseWork(obj, coverBase) } }.orEmpty()
    val pagination = root["pagination"].obj()
    val total = pagination?.int("totalCount") ?: works.size
    return WorksPage(works, page, total)
}
