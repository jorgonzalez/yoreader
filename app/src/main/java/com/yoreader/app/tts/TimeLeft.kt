package com.yoreader.app.tts

import kotlin.math.ceil

/**
 * How long the rest of an article takes to read aloud. The speed of each voice is
 * measured from the speech it actually produces (characters per second of audio),
 * scaled to 1× so a speed change applies at once; until a voice has been measured, a
 * typical speed is assumed.
 */
class TimeLeft {

    /** Per voice id: characters read, and seconds of audio at 1× they took. */
    private val chars = HashMap<String, Long>()
    private val seconds = HashMap<String, Double>()

    /** [count] characters of [lang] took [millis] ms of audio at speed [rate]. */
    fun measured(lang: String, count: Int, millis: Long, rate: Float) {
        if (count < MIN_SAMPLE_CHARS || millis <= 0 || rate <= 0f) return
        chars[lang] = (chars[lang] ?: 0L) + count
        seconds[lang] = (seconds[lang] ?: 0.0) + millis / 1000.0 * rate
    }

    /** Characters per second of [lang] at 1×. */
    fun pace(lang: String): Double {
        val c = chars[lang] ?: 0L
        val s = seconds[lang] ?: 0.0
        return if (c > 0 && s > 0) c / s else DEFAULT_PACE
    }

    /** Whole minutes (rounded up) to read [remaining] characters of [lang] at [rate]; 0 when nothing is left. */
    fun minutes(lang: String, remaining: Int, rate: Float): Int {
        if (remaining <= 0) return 0
        val secs = remaining / (pace(lang) * rate.coerceAtLeast(0.1f))
        return ceil(secs / 60).toInt().coerceAtLeast(1)
    }

    companion object {
        /** Characters per second at 1× before a voice has been measured (about 160 words a minute). */
        const val DEFAULT_PACE = 15.0

        /** Pieces shorter than this (a title, a single word) say little about the speed. */
        const val MIN_SAMPLE_CHARS = 20

        /** "6 min left", "2 h left", "1 h 20 min left". */
        fun label(minutes: Int): String = when {
            minutes < 60 -> "$minutes min left"
            minutes % 60 == 0 -> "${minutes / 60} h left"
            else -> "${minutes / 60} h ${minutes % 60} min left"
        }
    }
}
