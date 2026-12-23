package com.yoreader.app.tts

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The little we need from the engine's WAV files: PCM format, and adding silence in front. */
internal object Wav {

    class Format(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val dataStart: Int, val dataSize: Int) {
        val frameBytes get() = channels * bitsPerSample / 8
        val frames get() = if (frameBytes > 0) dataSize / frameBytes else 0
    }

    /** The format of a PCM WAV, or null if [bytes] isn't one. */
    fun format(bytes: ByteArray): Format? {
        if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var rate = 0
        var channels = 0
        var bits = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = b.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt " && size >= 16 && body + 16 <= bytes.size) {
                if (b.getShort(body).toInt() != 1) return null
                channels = b.getShort(body + 2).toInt()
                rate = b.getInt(body + 4)
                bits = b.getShort(body + 14).toInt()
            } else if (id == "data") {
                if (rate <= 0 || channels <= 0 || bits <= 0) return null
                // Engines writing as they go may leave the size at 0 or too big: use what's there.
                val available = bytes.size - body
                val data = if (size in 1..available) size else available
                return Format(rate, channels, bits, body, data)
            }
            if (size < 0) return null
            pos = body + size + (size and 1)
        }
        return null
    }

    /** [bytes] with [ms] of silence before the sound, as a plain 44-byte-header WAV; null if not PCM. */
    fun withSilenceFirst(bytes: ByteArray, ms: Long): ByteArray? {
        val f = format(bytes) ?: return null
        val silence = silenceFrames(f.sampleRate, ms) * f.frameBytes
        val data = silence + f.dataSize
        val out = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()); out.putInt(36 + data); out.put("WAVE".toByteArray())
        out.put("fmt ".toByteArray()); out.putInt(16); out.putShort(1); out.putShort(f.channels.toShort())
        out.putInt(f.sampleRate); out.putInt(f.sampleRate * f.frameBytes)
        out.putShort(f.frameBytes.toShort()); out.putShort(f.bitsPerSample.toShort())
        out.put("data".toByteArray()); out.putInt(data)
        out.position(44 + silence)
        out.put(bytes, f.dataStart, f.dataSize)
        return out.array()
    }

    fun silenceFrames(sampleRate: Int, ms: Long): Int = (sampleRate * ms / 1000).toInt()

    /**
     * How many frames of near-silence (below [threshold] of 32767) a 16-bit mono WAV
     * starts with, or ends with if [fromEnd]: the voice's own pause there. 0 if not PCM.
     */
    fun quietFrames(bytes: ByteArray, fromEnd: Boolean, threshold: Int = QUIET): Int {
        val f = format(bytes) ?: return 0
        if (f.bitsPerSample != 16 || f.channels != 1) return 0
        val n = f.dataSize / 2
        fun loud(i: Int): Boolean {
            val at = f.dataStart + 2 * i
            val sample = ((bytes[at].toInt() and 0xff) or (bytes[at + 1].toInt() shl 8)).toShort().toInt()
            return kotlin.math.abs(sample) >= threshold
        }
        var quiet = 0
        while (quiet < n && !loud(if (fromEnd) n - 1 - quiet else quiet)) quiet++
        return quiet
    }

    /** Below this a sample counts as silence (about -36 dB): the voices' pauses hum well under it. */
    private const val QUIET = 500
}
