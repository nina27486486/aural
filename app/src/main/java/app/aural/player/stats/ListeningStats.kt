package app.aural.player.stats

import app.aural.player.data.ListenSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayStat(val day: String, val seconds: Double, val tracks: Int)

object ListeningStats {
    const val MIN_SECONDS = 120.0

    fun projected(sessions: List<ListenSession>): List<ListenSession> =
        sessions.filter { it.listenSeconds.isFinite() && it.listenSeconds >= MIN_SECONDS }

    fun byDay(sessions: List<ListenSession>, zone: ZoneId = ZoneId.systemDefault()): List<DayStat> {
        return projected(sessions)
            .groupBy { dayOf(it.startedAt, zone) }
            .map { (day, items) -> DayStat(day, items.sumOf { it.listenSeconds }, items.size) }
            .sortedBy { it.day }
    }

    fun totalSeconds(sessions: List<ListenSession>): Double = projected(sessions).sumOf { it.listenSeconds }

    fun heatmap(sessions: List<ListenSession>, year: Int, zone: ZoneId = ZoneId.systemDefault()): Map<String, Int> {
        val days = byDay(sessions, zone).filter { it.day.startsWith("$year-") }
        return days.associate { stat ->
            val minutes = stat.seconds / 60.0
            val level = when {
                minutes <= 0 -> 0
                minutes < 10 -> 1
                minutes < 60 -> 2
                minutes <= 120 -> 3
                else -> 4
            }
            stat.day to level
        }
    }

    private fun dayOf(epochMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toString()

    fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = LocalDate.now(zone)
}
