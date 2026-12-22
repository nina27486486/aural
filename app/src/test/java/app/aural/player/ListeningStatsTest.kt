package app.aural.player

import app.aural.player.data.ListenSession
import app.aural.player.stats.ListeningStats
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

class ListeningStatsTest {
    @Test
    fun ignoresShortSessions() {
        val sessions = listOf(
            ListenSession(1, "a", "t", 0, 10_000, 10.0, "MAIN"),
            ListenSession(1, "a", "t", 0, 180_000, 180.0, "MAIN")
        )
        assertEquals(180.0, ListeningStats.totalSeconds(sessions), 0.01)
        assertEquals(1, ListeningStats.byDay(sessions, ZoneOffset.UTC).size)
    }
}
