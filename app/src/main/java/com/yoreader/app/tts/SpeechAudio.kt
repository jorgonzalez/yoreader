package com.yoreader.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * Plays speech in our own process: the speech engine writes each piece of text to a
 * WAV file ([Part]), a couple of pieces ahead, and this streams them, one after the
 * other, into a single audio track for the whole run.
 *
 * Why our own playback: Android sends headphone, car and watch media buttons to the
 * app that last played sound. When the engine spoke for us, that was the engine (or
 * whichever app played before it), so the buttons didn't reach our media session.
 *
 * Why one track: starting a new player for each piece cut the first moment of sound
 * after the start, so the first word of a paragraph was sometimes half heard ("ando"
 * for "Cuando"), even after silence. The pause before each piece is silence written
 * into the stream too, so the sound never stops and restarts until the run ends.
 *
 * Where the voice is comes from the track's play position: which piece's frames are
 * playing, and within it the engine's word marks (onRangeStart gives each word's audio
 * frame); engines without them get an estimate by time. Everything here runs on its own
 * audio thread ([loop]), except the blocking writes into the track: on the main thread,
 * a busy screen (a new chapter loading) delayed the checks that keep the track fed, the
 * track ran dry and the next words were clipped. [Events] still come on the main thread.
 */
internal class SpeechAudio(context: Context, private val listener: Events) {

    interface Events {
        /** Run [run] is speaking chunk [index] at character [offset] (a piece started or a word went by). */
        fun at(run: Int, index: Int, offset: Int)

        /** The last piece of run [run] has been played (called off the main thread). */
        fun ended(run: Int)

        fun failed(run: Int, message: String)

        /** A piece of run [run], [chars] characters long, came out as [millis] ms of speech. */
        fun measured(run: Int, chars: Int, millis: Long)
    }

    /**
     * A piece of chunk [index] starting at character [from] of it; [text] is what the
     * engine reads, at voice [pitch] (1 = normal), followed by [pauseAfterMs] of silence.
     * [original] turns an offset in [text] into one from [from] in the chunk, for text
     * the voice gets respelled ("kWh" in words). [gapBeforeMs]: the whole pause from
     * the last sound of the piece before to this one's first, the voice's own silence
     * at both ends included, so it's the same whatever the voice leaves; null: the
     * piece before's [pauseAfterMs] (at least [MIN_SILENCE_MS]) on top of the voice's.
     */
    class Part(
        val index: Int,
        val from: Int,
        val text: String,
        val pauseAfterMs: Long,
        val pitch: Float = 1f,
        val original: (Int) -> Int = { it },
        val gapBeforeMs: Long? = null,
    ) {
        fun id(run: Int) = "$run:$index:$from"
    }

    private class Audio(val file: File, @Volatile var silenceMs: Long) {
        var sampleRate = 0
        /** The engine's word marks, as it gives them: (start, frame). */
        val marks = ArrayList<Pair<Int, Int>>()
        /** 16-bit mono samples to play, the silence first; null until read. */
        var pcm: ByteArray? = null
        /** (audio frame in [pcm], character offset) of each word once checked; null: not usable. */
        var words: List<Pair<Int, Int>>? = null
        /** Where this piece starts in the track (frames), once written to it. */
        var startFrame = -1L
        var frames = 0L
    }

    private val appContext = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("speech-audio", Process.THREAD_PRIORITY_AUDIO).apply { start() }
    private val loop = Handler(thread.looper)
    /** For the position poll only: [halt] clears it. */
    private val timers = Handler(thread.looper)
    /** [listener], called on the main thread ([Events.ended] off it, as before). */
    private val events = object : Events {
        override fun at(run: Int, index: Int, offset: Int) { ui.post { listener.at(run, index, offset) } }
        override fun ended(run: Int) = listener.ended(run)
        override fun failed(run: Int, message: String) { ui.post { listener.failed(run, message) } }
        override fun measured(run: Int, chars: Int, millis: Long) { ui.post { listener.measured(run, chars, millis) } }
    }
    private val background = Executors.newSingleThreadExecutor()
    /** Writes into the track, waiting while its buffer is full. */
    private val writer = Executors.newSingleThreadExecutor()
    private val dir = File(appContext.cacheDir, "speech")
    private val wakeLock = (appContext.getSystemService(Context.POWER_SERVICE) as PowerManager)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yoreader:speech")
        .apply { setReferenceCounted(false) }

    private var run = NONE
    private var parts: List<Part> = emptyList()
    private var synthesize: (Part, File) -> Boolean = { _, _ -> false }
    private val audio = HashMap<Int, Audio>()
    private val byId = HashMap<String, Int>()
    /** The next piece to ask the engine for. */
    private var requested = 0
    /** The next piece to write into the track, and whether a write is under way. */
    private var nextToWrite = 0
    private var writing = false
    /** The piece being heard; -1 before the first. */
    private var current = -1
    /** Read by the writer too: a write gives up once its track is no longer this one. */
    @Volatile private var track: AudioTrack? = null
    private var trackRate = 0
    /** Frames written into the track so far. */
    private var written = 0L
    /** Times silence was written because the engine was behind (see [keepFed]). */
    private var fills = 0
    /**
     * Since when (uptime ms) the run has been waiting for a piece the engine hasn't made:
     * from the start, and from the first silence [keepFed] adds; 0 while pieces come.
     */
    private var waitingSince = 0L
    private var lastOffset = -1
    /**
     * The run last started or stopped, set at once on the caller's thread: until [loop]
     * gets to it, the old run must not ask the engine for more (its queue was just cleared).
     */
    @Volatile private var latest = NONE

    /**
     * Starts run [run]: [parts] in order, after a short silence (so Bluetooth outputs are
     * awake when the first word comes). [synthesize] asks the engine to write a part to a
     * file under the part's id; false if it refused.
     */
    fun start(run: Int, parts: List<Part>, synthesize: (Part, File) -> Boolean) {
        latest = run
        onLoop { begin(run, parts, synthesize) }
    }

    private fun begin(run: Int, parts: List<Part>, synthesize: (Part, File) -> Boolean) {
        halt()
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        this.run = run
        waitingSince = SystemClock.uptimeMillis()
        this.parts = parts
        this.synthesize = synthesize
        wakeLock.acquire(WAKE_MS)
        requestMore()
        timers.post(poll)
    }

    /** Stops playing and forgets the run; the engine's late callbacks are ignored. */
    fun stop() {
        latest = NONE
        onLoop { end() }
    }

    private fun end() {
        halt()
        run = NONE
        dir.listFiles()?.forEach { it.delete() }
    }

    // Engine callbacks (any thread).

    fun began(id: String?, sampleRate: Int) = onLoop { find(id)?.sampleRate = sampleRate }

    fun word(id: String?, start: Int, frame: Int) = onLoop { find(id)?.marks?.add(start to frame) }

    fun written(id: String?) = onLoop {
        val k = byId[id] ?: return@onLoop
        val a = audio[k] ?: return@onLoop
        val marks = ArrayList(a.marks)
        val length = parts[k].text.length
        val gapBefore = if (k == 0) null else parts[k].gapBeforeMs
        val trimTail = parts.getOrNull(k + 1)?.gapBeforeMs != null
        background.execute {
            // Read the file, put the pause in front of the speech, and check the word marks.
            var pcm: ByteArray? = null
            var words: List<Pair<Int, Int>>? = null
            var rate = a.sampleRate
            try {
                val bytes = a.file.readBytes()
                a.file.delete()
                val f = Wav.format(bytes)
                if (f != null && f.channels == 1 && f.bitsPerSample == 16) {
                    rate = f.sampleRate
                    // An exact pause before this piece: what the voice left at its start
                    // counts, and the piece before kept only [KEEP_TAIL_MS] of its own.
                    gapBefore?.let { gap ->
                        val leadMs = Wav.quietFrames(bytes, fromEnd = false) * 1000L / rate
                        a.silenceMs = (gap - KEEP_TAIL_MS - leadMs).coerceAtLeast(0)
                    }
                    // The piece after has an exact pause: drop this one's trailing silence.
                    val cut = if (!trimTail) 0 else
                        (Wav.quietFrames(bytes, fromEnd = true) - Wav.silenceFrames(rate, KEEP_TAIL_MS)).coerceAtLeast(0)
                    val padded = Wav.withSilenceFirst(bytes, a.silenceMs)
                    if (padded != null) pcm = padded.copyOfRange(44, padded.size - cut * 2)
                    val shift = Wav.silenceFrames(rate, a.silenceMs)
                    words = SpeechMarks.words(marks, length, rate, f.frames.toLong())?.map { (frame, offset) -> frame + shift to offset }
                } else {
                    Log.w(TAG, "Not 16-bit mono PCM: ${a.file.name}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read ${a.file.name}", e)
            }
            onLoop {
                if (audio[k] !== a) return@onLoop
                if (pcm == null) {
                    val r = run
                    halt()
                    events.failed(r, "Couldn't play the speech")
                    return@onLoop
                }
                a.sampleRate = rate
                a.words = words
                a.pcm = pcm
                a.frames = pcm.size / 2L
                if (rate > 0) events.measured(run, length, a.frames * 1000 / rate - a.silenceMs)
                feed()
            }
        }
    }

    fun error(id: String?, message: String) = onLoop {
        if (byId[id] != null) {
            val r = run
            halt()
            events.failed(r, message)
        }
    }

    private fun find(id: String?): Audio? = byId[id]?.let { audio[it] }

    /** Asks for pieces up to [AHEAD] past the one being heard. */
    private fun requestMore() {
        while (requested < parts.size && requested <= current.coerceAtLeast(0) + AHEAD) {
            if (run != latest) return
            val k = requested++
            val part = parts[k]
            val silence = if (k == 0) LEAD_IN_MS else parts[k - 1].pauseAfterMs.coerceAtLeast(MIN_SILENCE_MS)
            val a = Audio(File(dir, "$run-$k.wav"), silence)
            audio[k] = a
            byId[part.id(run)] = k
            if (!synthesize(part, a.file)) {
                val r = run
                halt()
                events.failed(r, "Text-to-speech couldn't make the audio")
                return
            }
        }
    }

    /** Writes the next piece into the track once it's ready and the previous one is in. */
    private fun feed() {
        if (writing || nextToWrite >= parts.size) return
        val k = nextToWrite
        val a = audio[k] ?: return
        val pcm = a.pcm ?: return
        val t = trackFor(a.sampleRate) ?: return
        writing = true
        waitingSince = 0L
        a.startFrame = written
        written += a.frames
        a.pcm = null
        wakeLock.acquire(WAKE_MS)
        val r = run
        // After the last piece, silence to push its end through the track's buffer.
        val tail = if (k == parts.lastIndex) ByteArray(a.sampleRate * 2 * (BUFFER_MS + 300) / 1000) else ByteArray(0)
        writer.execute {
            val ok = writeAll(t, pcm, tail)
            onLoop {
                if (run != r || track !== t) return@onLoop
                writing = false
                if (!ok) {
                    halt()
                    events.failed(r, "Couldn't play the speech")
                    return@onLoop
                }
                nextToWrite = k + 1
                feed()
            }
        }
    }

    /**
     * Writes [chunks] into [t], waiting while its buffer is full (writer thread). False
     * if the track refused; stops early, true, once [t] is no longer the run's track.
     */
    private fun writeAll(t: AudioTrack, vararg chunks: ByteArray): Boolean {
        for (data in chunks) {
            var at = 0
            while (at < data.size && track === t) {
                val n = t.write(data, at, data.size - at, AudioTrack.WRITE_NON_BLOCKING)
                when {
                    n < 0 -> return false
                    n == 0 -> Thread.sleep(WAIT_MS)
                    else -> at += n
                }
            }
        }
        return true
    }

    /**
     * Keeps the track from running dry while the engine is behind (many short paragraphs
     * in a row, a slow phone): when the next piece isn't ready and less than [FILL_BELOW_MS]
     * of sound is left, writes [FILL_MS] of silence. A dry track restarts with a fade-in
     * (and Bluetooth may have to wake up), which clipped the next piece's first word; a
     * slightly longer pause is better. Pieces' start frames count the silence, so word
     * positions stay right.
     */
    private fun keepFed(t: AudioTrack, head: Long) {
        if (writing || nextToWrite == 0 || nextToWrite >= parts.size) return
        if (audio[nextToWrite]?.pcm != null) return
        if (written - head > trackRate.toLong() * FILL_BELOW_MS / 1000) return
        val frames = trackRate * FILL_MS / 1000
        if (waitingSince == 0L) waitingSince = SystemClock.uptimeMillis()
        writing = true
        written += frames
        fills++
        Log.d(TAG, "Engine behind: $FILL_MS ms of silence before piece $nextToWrite ($fills times)")
        val r = run
        writer.execute {
            val ok = writeAll(t, ByteArray(frames * 2))
            onLoop {
                if (run != r || track !== t) return@onLoop
                writing = false
                if (!ok) {
                    halt()
                    events.failed(r, "Couldn't play the speech")
                    return@onLoop
                }
                feed()
            }
        }
    }

    /** The run's track, made for the first piece; null (and the run fails) if the voice changed rate. */
    private fun trackFor(rate: Int): AudioTrack? {
        track?.let {
            if (rate == trackRate) return it
            Log.w(TAG, "Sample rate changed from $trackRate to $rate")
            val r = run
            halt()
            events.failed(r, "Couldn't play the speech")
            return null
        }
        return try {
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(min, rate * 2 * BUFFER_MS / 1000))
                .build()
                .also {
                    it.play()
                    track = it
                    trackRate = rate
                    written = 0
                }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open the audio track", e)
            val r = run
            halt()
            events.failed(r, "Couldn't play the speech")
            null
        }
    }

    /** Follows the track's play position: the piece and word being heard, and the end of the run. */
    private val poll = object : Runnable {
        override fun run() {
            if (gaveUp()) return
            val t = track
            if (t != null) {
                val head = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                keepFed(t, head)
                // The piece being heard: the last one written that has started.
                var k = current.coerceAtLeast(0)
                while (audio[k + 1]?.let { it.startFrame in 0..head } == true) k++
                val a = audio[k]
                if (a != null && a.startFrame in 0..head) {
                    if (k != current) {
                        // The pieces before it are done.
                        for (j in current.coerceAtLeast(0) until k) audio.remove(j)
                        current = k
                        lastOffset = -1
                        requestMore()
                    }
                    report(k, a, head - a.startFrame)
                    if (k == parts.lastIndex && head >= a.startFrame + a.frames) {
                        val r = run
                        halt()
                        background.execute { events.ended(r) }
                        return
                    }
                }
            }
            timers.postDelayed(this, POLL_MS)
        }
    }

    /** Reports where in piece [k] the voice is, [into] frames after its start. */
    private fun report(k: Int, a: Audio, into: Long) {
        val part = parts[k]
        val ms = into * 1000 / a.sampleRate
        // Still in the pause before this piece: the previous one is what was heard last.
        if (ms < a.silenceMs) return
        val words = a.words
        val offset = if (words != null) {
            words.lastOrNull { it.first <= into }?.second ?: 0
        } else {
            // No usable word marks from this engine: estimate by time.
            val total = (a.frames * 1000 / a.sampleRate - a.silenceMs).coerceAtLeast(1)
            (part.text.length * (ms - a.silenceMs) / total).toInt().coerceIn(0, part.text.length)
        }
        if (offset != lastOffset) {
            lastOffset = offset
            events.at(run, part.index, part.from + part.original(offset.coerceAtMost(part.text.length)))
        }
    }

    /**
     * Ends the run if the engine has made nothing for [GIVE_UP_MS]: it stopped answering
     * (seen in yolibro: a piece that never came, and silence added for half an hour). Left
     * alone, the run would keep the output, the poll and the foreground service going,
     * and the battery with them, until stopped by hand.
     */
    private fun gaveUp(): Boolean {
        if (waitingSince == 0L || SystemClock.uptimeMillis() - waitingSince < GIVE_UP_MS) return false
        Log.w(TAG, "No audio from the engine for piece $nextToWrite in ${GIVE_UP_MS / 1000} s: giving up")
        val r = run
        halt()
        events.failed(r, "The voice stopped answering. Tap play to try again.")
        return true
    }

    private fun halt() {
        timers.removeCallbacksAndMessages(null)
        track?.let { t ->
            track = null
            try {
                t.pause()
                t.flush()
            } catch (e: IllegalStateException) {
                // Already released.
            }
            // After the write under way gives up (it checks [track]).
            writer.execute { t.release() }
        }
        audio.clear()
        byId.clear()
        requested = 0
        nextToWrite = 0
        writing = false
        current = -1
        written = 0
        fills = 0
        waitingSince = 0L
        lastOffset = -1
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun onLoop(action: () -> Unit) {
        if (Looper.myLooper() == thread.looper) action() else loop.post(action)
    }

    private companion object {
        const val TAG = "SpeechAudio"
        const val NONE = Int.MIN_VALUE
        /** Pieces made ahead of the one being heard. */
        const val AHEAD = 2
        const val POLL_MS = 150L
        /** Silence before speech (re)starts, so its first word isn't clipped. */
        const val LEAD_IN_MS = 250L
        /** The least silence before each later piece. */
        const val MIN_SILENCE_MS = 120L
        /** The voice's silence kept after a piece followed by an exact pause, so its last sound fades naturally. */
        const val KEEP_TAIL_MS = 30L
        /** How much sound the track holds ahead of what's heard. */
        const val BUFFER_MS = 500
        /**
         * Below this much sound left in the track, with the next piece not ready, silence is
         * added. Counted from the play position, so it includes what the system has already
         * taken from the track for the speaker: the margin must cover that too.
         */
        const val FILL_BELOW_MS = 350
        /** Silence added each time (the poll looks again every [POLL_MS]). */
        const val FILL_MS = 200
        /** How long to wait for a piece the engine hasn't made before giving up. */
        const val GIVE_UP_MS = 20_000L
        /** How long the writer waits for room in the track. */
        const val WAIT_MS = 20L
        /** Held while speaking (renewed every piece), so pauses don't let the CPU sleep. */
        const val WAKE_MS = 10 * 60_000L
    }
}
