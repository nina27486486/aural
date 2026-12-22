package app.aural.player

import app.aural.player.subtitle.SubtitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleParserTest {
    @Test
    fun parseLrc() {
        val cues = SubtitleParser.parse("[00:01.00]你好\n[00:03.50]世界", "demo.lrc")
        assertEquals(2, cues.size)
        assertEquals("你好", cues[0].text)
        assertEquals(1000L, cues[0].startMs)
        assertEquals("世界", SubtitleParser.cueAt(cues, 3600)?.text)
    }

    @Test
    fun parseVtt() {
        val raw = """
            WEBVTT

            00:00:01.000 --> 00:00:02.000
            第一句
        """.trimIndent()
        val cues = SubtitleParser.parse(raw, "demo.vtt")
        assertTrue(cues.isNotEmpty())
        assertEquals("第一句", cues[0].text)
    }
}
