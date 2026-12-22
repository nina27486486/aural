package app.aural.player.subtitle

data class Cue(val startMs: Long, val endMs: Long, val text: String)

object SubtitleParser {
    fun parse(raw: String, fileName: String = ""): List<Cue> {
        val text = raw.replace("\uFEFF", "").replace("\r\n", "\n")
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".lrc") || text.contains(Regex("""\[\d{1,2}:\d{2}""")) -> parseLrc(text)
            lower.endsWith(".srt") || text.contains("-->") && !text.contains("WEBVTT") -> parseSrt(text)
            else -> parseVtt(text)
        }
    }

    fun cueAt(cues: List<Cue>, positionMs: Long): Cue? =
        cues.lastOrNull { positionMs in it.startMs until it.endMs } ?: cues.lastOrNull { positionMs >= it.startMs && positionMs - it.startMs < 4000 }

    private fun parseLrc(text: String): List<Cue> {
        val stamps = mutableListOf<Pair<Long, String>>()
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)""")
        text.lineSequence().forEach { line ->
            regex.findAll(line).forEach { match ->
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val frac = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                val body = match.groupValues[4].trim()
                if (body.isNotEmpty()) stamps += (min * 60_000 + sec * 1000 + frac) to body
            }
        }
        return stamps.sortedBy { it.first }.mapIndexed { index, (start, body) ->
            val end = stamps.getOrNull(index + 1)?.first ?: (start + 4000)
            Cue(start, end, body)
        }
    }

    private fun parseSrt(text: String): List<Cue> = parseTimed(text, ',')

    private fun parseVtt(text: String): List<Cue> = parseTimed(text.replace("WEBVTT", ""), '.')

    private fun parseTimed(text: String, fracSep: Char): List<Cue> {
        val cues = mutableListOf<Cue>()
        val blocks = text.split(Regex("\n\\s*\n"))
        val time = Regex("""(\d{1,2}:)?(\d{2}):(\d{2})[.$fracSep](\d{1,3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.$fracSep](\d{1,3})""")
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val timeLine = lines.firstOrNull { it.contains("-->") } ?: continue
            val match = time.find(timeLine) ?: continue
            val start = toMs(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
            val end = toMs(match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8])
            val body = lines.dropWhile { !it.contains("-->") }.drop(1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "")
                .trim()
            if (body.isNotEmpty()) cues += Cue(start, end, body)
        }
        return cues
    }

    private fun toMs(hour: String, min: String, sec: String, frac: String): Long {
        val h = hour.removeSuffix(":").toLongOrNull() ?: 0L
        val m = min.toLong()
        val s = sec.toLong()
        val f = frac.padEnd(3, '0').take(3).toLong()
        return ((h * 3600) + (m * 60) + s) * 1000 + f
    }
}
