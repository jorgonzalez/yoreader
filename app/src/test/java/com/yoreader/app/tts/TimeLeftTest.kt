package com.yoreader.app.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeLeftTest {

    @Test
    fun unmeasuredVoiceUsesTypicalPace() {
        val t = TimeLeft()
        // 15 characters a second at 1×: 900 a minute.
        assertEquals(1, t.minutes("en", 900, 1f))
        assertEquals(2, t.minutes("en", 901, 1f))
        assertEquals(1, t.minutes("en", 1800, 2f))
    }

    @Test
    fun nothingLeftIsZeroAndAnyRemainderIsAtLeastAMinute() {
        val t = TimeLeft()
        assertEquals(0, t.minutes("en", 0, 1f))
        assertEquals(1, t.minutes("en", 10, 3f))
    }

    @Test
    fun measuredPaceIsScaledToNormalSpeed() {
        val t = TimeLeft()
        // 200 characters in 10 s at 2×: 10 characters a second at 1×.
        t.measured("es", 200, 10_000, 2f)
        assertEquals(10.0, t.pace("es"), 0.001)
        // 1200 characters at 1×: 120 s.
        assertEquals(2, t.minutes("es", 1200, 1f))
        assertEquals(1, t.minutes("es", 1200, 2f))
        // Other voices keep their own pace.
        assertEquals(TimeLeft.DEFAULT_PACE, t.pace("en"), 0.001)
    }

    @Test
    fun measurementsAddUpAndShortPiecesAreIgnored() {
        val t = TimeLeft()
        t.measured("en", 100, 10_000, 1f)
        t.measured("en", 300, 10_000, 1f)
        t.measured("en", 5, 60_000, 1f) // a title: ignored
        assertEquals(20.0, t.pace("en"), 0.001)
    }

    @Test
    fun labels() {
        assertEquals("6 min left", TimeLeft.label(6))
        assertEquals("2 h left", TimeLeft.label(120))
        assertEquals("1 h 20 min left", TimeLeft.label(80))
    }
}
