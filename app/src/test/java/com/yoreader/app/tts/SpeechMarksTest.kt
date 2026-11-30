package com.yoreader.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechMarksTest {
    // A 120-character text, 5 s of audio at 24 kHz.
    private val frames = 120_000L

    @Test
    fun usesTheDocumentedOrder() {
        val marks = listOf(0 to 360, 4 to 9_000, 10 to 30_000) // (start, frame)
        assertEquals(listOf(360 to 0, 9_000 to 4, 30_000 to 10), SpeechMarks.words(marks, 120, 24_000, frames))
    }

    @Test
    fun undoesSwappedNumbers() {
        // What Google's engine gives when writing to a file: frame first.
        val marks = listOf(360 to 1, 9_000 to 4, 30_000 to 10)
        assertEquals(listOf(360 to 1, 9_000 to 4, 30_000 to 10), SpeechMarks.words(marks, 120, 24_000, frames))
    }

    @Test
    fun givesUpOnMarksThatCantPlaceWords() {
        assertNull(SpeechMarks.words(listOf(1 to 360), 120, 24_000, frames)) // one mark
        assertNull(SpeechMarks.words(listOf(0 to 0, 5 to 0, 9 to 0), 120, 24_000, frames)) // no frames
        assertNull(SpeechMarks.words(listOf(0 to 500_000, 5 to 900_000), 120, 24_000, frames)) // past the end
    }
}
