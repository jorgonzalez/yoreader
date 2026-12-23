package com.yoreader.app.tts

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavTest {

    /** A 16-bit mono WAV at [rate] holding [samples], with an extra chunk before "data" when [list]. */
    private fun wav(rate: Int, samples: ShortArray, list: Boolean = false, dataSize: Int? = null): ByteArray {
        val extra = if (list) 8 + 4 else 0
        val data = samples.size * 2
        val b = ByteBuffer.allocate(44 + extra + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + extra + data); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1)
        b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        if (list) { b.put("LIST".toByteArray()); b.putInt(4); b.put("INFO".toByteArray()) }
        b.put("data".toByteArray()); b.putInt(dataSize ?: data)
        samples.forEach { b.putShort(it) }
        return b.array()
    }

    @Test
    fun readsTheFormatPastOtherChunks() {
        val f = Wav.format(wav(24_000, shortArrayOf(1, 2, 3), list = true))!!
        assertEquals(24_000, f.sampleRate)
        assertEquals(3, f.frames)
        assertEquals(56, f.dataStart)
    }

    @Test
    fun usesTheBytesThereWhenTheSizeWasLeftOpen() {
        assertEquals(3, Wav.format(wav(16_000, shortArrayOf(1, 2, 3), dataSize = 0))!!.frames)
        assertEquals(3, Wav.format(wav(16_000, shortArrayOf(1, 2, 3), dataSize = Int.MAX_VALUE))!!.frames)
    }

    @Test
    fun putsSilenceBeforeTheSound() {
        val out = Wav.withSilenceFirst(wav(1_000, shortArrayOf(7, -7), list = true), 3)!!
        val f = Wav.format(out)!!
        assertEquals(1_000, f.sampleRate)
        assertEquals(5, f.frames)
        val samples = ByteBuffer.wrap(out, 44, 10).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val read = ShortArray(5).also { samples.get(it) }
        assertArrayEquals(shortArrayOf(0, 0, 0, 7, -7), read)
    }

    @Test
    fun leavesOtherFilesAlone() {
        assertNull(Wav.format("not a wav at all".toByteArray()))
        assertNull(Wav.withSilenceFirst(ByteArray(0), 100))
    }

    @Test
    fun quietFramesAtEachEnd() {
        // 3 quiet, 2 loud (one negative), 4 quiet (a soft hum under the threshold).
        val samples = shortArrayOf(0, 10, -20, 9000, -9000, 100, -100, 0, 499)
        val bytes = wav(1000, samples)
        assertEquals(3, Wav.quietFrames(bytes, fromEnd = false))
        assertEquals(4, Wav.quietFrames(bytes, fromEnd = true))
        assertEquals(3, Wav.quietFrames(wav(1000, shortArrayOf(0, 0, 0)), fromEnd = true)) // all quiet
        assertEquals(0, Wav.quietFrames(ByteArray(10), fromEnd = false)) // not a WAV
    }
}
