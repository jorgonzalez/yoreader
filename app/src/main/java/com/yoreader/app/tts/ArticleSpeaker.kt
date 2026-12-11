package com.yoreader.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Reads one article at a time with Android's TextToSpeech. App-wide (lives in the
 * Application), so reading continues while the user moves around the app.
 *
 * The speech engine runs in its own process, which Android keeps at high priority for
 * as long as the app holds it. So the engine is shut down [RELEASE_AFTER_MS] after
 * reading stops, pauses or fails, and started again (in under a second) when needed.
 */
class ArticleSpeaker(
    context: Context,
    /** Ids of the read-aloud languages turned on in Options ([TtsLanguages]). */
    private val enabledLanguages: () -> Set<String> = { TtsLanguages.DEFAULT_ENABLED },
) {

    enum class Status { IDLE, PREPARING, SPEAKING, PAUSED }

    data class State(
        val status: Status = Status.IDLE,
        val articleId: Long? = null,
        val title: String = "",
        /** 0-based index of the chunk being read, and how many there are. */
        val position: Int = 0,
        val total: Int = 0,
        /** Shown once by the UI when something went wrong, e.g. no Spanish voice. */
        val error: String? = null,
        /** Set when reading a web page opened in the app rather than a stored article. */
        val pageUrl: String? = null,
        /** Id of the voice being used ([TtsLanguages]): "es", "en", "pt-BR"... */
        val language: String = "en",
        /**
         * The paragraph being read, as an index into title + paragraphs given to [play]
         * (0 is the title), and how far into it (0..1, by characters). Lets the reader
         * show and follow the text being read.
         */
        val paragraph: Int = 0,
        val paragraphProgress: Float = 0f,
        /** Which version of the text is being read (e.g. "cleaned" or "feed"), as given to [play]. */
        val contentKey: String? = null,
        /** About how many minutes of reading are left, rounded up ([TimeLeft]); 0 when unknown. */
        val minutesLeft: Int = 0,
    ) {
        val isActive get() = articleId != null && status != Status.IDLE
    }

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _rate = MutableStateFlow(prefs.getFloat(KEY_RATE, SpeechRate.NORMAL))

    /**
     * Speech speed of the voice in use. Each language keeps its own (some voices need to
     * go faster than others), across articles and app restarts.
     */
    val rate: StateFlow<Float> = _rate

    /** [lang]'s own speed; one never set starts at the speed shared before speeds were per language. */
    private fun rateFor(lang: String): Float =
        prefs.getFloat(SpeechRate.key(lang), prefs.getFloat(KEY_RATE, SpeechRate.NORMAL))

    private val _voices = MutableStateFlow<Set<String>?>(null)

    /**
     * Ids of the [TtsLanguages] this phone has a voice for; null until the speech engine
     * has been asked ([checkVoices], or the first time something is read).
     */
    val voices: StateFlow<Set<String>?> = _voices

    private var tts: TextToSpeech? = null

    /**
     * Plays the speech the engine writes to files, as one continuous stream, so the
     * first word of a paragraph isn't cut and media buttons reach us ([SpeechAudio]).
     */
    private val audio = SpeechAudio(context, object : SpeechAudio.Events {
        override fun at(run: Int, index: Int, offset: Int) {
            if (run != session) return
            spokenOffset = offset
            _state.update { if (it.status == Status.IDLE) it else at(it.copy(status = Status.SPEAKING), index, offset) }
        }

        // Called off the main thread.
        override fun ended(run: Int) {
            handler.post { if (run == session) finished() }
        }

        override fun failed(run: Int, message: String) {
            if (run == session) fail(message)
        }

        override fun measured(run: Int, chars: Int, millis: Long) {
            if (run != session) return
            timeLeft.measured(_state.value.language, chars, millis, _rate.value)
            retime()
        }
    })

    /** Measures each voice's speed, for the time left. */
    private val timeLeft = TimeLeft()

    /** Stops the engine and the playback (callers bump [session] first). */
    private fun halt() {
        tts?.stop()
        audio.stop()
    }

    /** Read to the end of the article. */
    private fun finished() {
        session++
        _state.value = State()
        releaseLater()
    }
    private var engineReady = false
    /** Runs once the engine has initialized. */
    private var pendingStart: (() -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper())
    private val releaseEngine = Runnable { releaseIfIdle() }

    private var chunks: List<String> = emptyList()
    /** For each chunk: its paragraph (index into title + paragraphs), and where in it it starts. */
    private var chunkParagraph = IntArray(0)
    private var chunkStart = IntArray(0)
    private var paragraphLength = IntArray(0)
    /** For each chunk: how many characters the chunks after it hold. */
    private var charsAfter = IntArray(0)
    /**
     * Character offset, within the chunk being read, of the word being spoken (from
     * onRangeStart). Lets a speed change or pause continue near where the listener is,
     * instead of from the start of the chunk. Stays 0 on engines that don't report it.
     */
    @Volatile private var spokenOffset = 0
    /** Identifies where the text comes from ("feed:12", "site:elplural.com"), for language choices. */
    private var sourceKey: String? = null
    /** Where to continue after a pause: chunk offset of the interrupted sentence/word. */
    private var resumeOffset = 0
    private var locale: Locale = Locale.getDefault()
    /** Bumped on every start/stop so callbacks from an older run are ignored. */
    @Volatile private var session = 0

    /**
     * Starts reading [paragraphs] (title first) in [language] (a detected or declared
     * language such as "es" or "pt", a voice id like "pt-BR", or null for the device
     * default), among the languages turned on. Replaces whatever was being read.
     * [pageUrl] marks a web page (not a stored article), so the UI can link back to it.
     * Reading starts at paragraph [fromParagraph] (0 is the title).
     */
    fun play(
        articleId: Long,
        title: String,
        paragraphs: List<String>,
        language: String?,
        pageUrl: String? = null,
        sourceKey: String? = null,
        contentKey: String? = null,
        fromParagraph: Int = 0,
    ) {
        val all = listOf(title) + paragraphs
        // Chunks never span paragraphs (long ones are split), so each chunk maps to one.
        val pieces = all.flatMapIndexed { i, p ->
            var start = 0
            SpeechText.chunks(listOf(p)).map { c ->
                val at = p.indexOf(c.take(40), start).takeIf { it >= 0 } ?: start
                start = at + c.length
                Triple(i, at, c)
            }
        }
        val text = pieces.map { it.third }
        if (text.isEmpty()) return
        session++
        chunks = text
        chunkParagraph = pieces.map { it.first }.toIntArray()
        chunkStart = pieces.map { it.second }.toIntArray()
        paragraphLength = all.map { it.length.coerceAtLeast(1) }.toIntArray()
        charsAfter = IntArray(text.size).also { after ->
            for (i in text.size - 2 downTo 0) after[i] = after[i + 1] + text[i + 1].length
        }
        this.sourceKey = sourceKey
        // A language the user picked for this source wins over detection; then the
        // detected one, the phone's own language, and else the first one turned on.
        val choices = readingLanguages()
        val sample = all.joinToString("\n").take(20_000)
        val lang = sourceKey?.let { prefs.getString(KEY_LANG_PREFIX + it, null) }?.takeIf { it in choices }
            ?: TtsLanguages.voiceFor(language, choices, sample)
            ?: TtsLanguages.voiceFor(Locale.getDefault().language, choices, sample)
            ?: choices.firstOrNull { it == "en" }
            ?: choices.first()
        locale = localeFor(lang)
        _rate.value = rateFor(lang)
        val first = chunkParagraph.indexOfFirst { it >= fromParagraph }.coerceAtLeast(0)
        _state.value = at(
            State(
                Status.PREPARING, articleId, title, first, text.size, pageUrl = pageUrl, language = lang,
                contentKey = contentKey,
            ),
            first, 0,
        )
        withEngine { speakFrom(first) }
    }

    /**
     * While reading (or paused), goes on from paragraph [paragraph] of the same text
     * (a tap on it). False when nothing is being read, so the caller starts reading.
     */
    fun readFromParagraph(paragraph: Int): Boolean {
        val s = _state.value
        if (!s.isActive) return false
        val chunk = chunkParagraph.indexOfFirst { it >= paragraph }.takeIf { it >= 0 } ?: return false
        session++ // the stop below triggers callbacks we don't want to act on
        halt()
        resumeOffset = 0
        _state.update { at(it.copy(status = Status.PREPARING), chunk, 0) }
        withEngine { speakFrom(chunk) }
        return true
    }

    fun pause() {
        val s = _state.value
        if (s.status != Status.SPEAKING) return
        session++ // the stop below triggers callbacks we don't want to act on
        halt()
        resumeOffset = currentResumePoint(s.position)
        _state.update { it.copy(status = Status.PAUSED) }
        releaseLater()
    }

    /** Continues from the sentence (or word) that was interrupted. */
    fun resume() {
        val s = _state.value
        if (s.status != Status.PAUSED) return
        session++
        _state.update { it.copy(status = Status.PREPARING) }
        val offset = resumeOffset
        withEngine { speakFrom(s.position, offset) }
    }

    fun stop() {
        session++
        pendingStart = null
        halt()
        _state.value = State()
        releaseLater()
    }

    fun faster() = setRate(SpeechRate.faster(_rate.value))

    fun slower() = setRate(SpeechRate.slower(_rate.value))

    private fun setRate(value: Float) {
        if (value == _rate.value) return
        _rate.value = value
        prefs.edit().putFloat(SpeechRate.key(_state.value.language), value).apply()
        retime()
        // Engines apply a new rate only to text queued after it, so re-queue from the
        // sentence being read (or the word, in a very long sentence) at the new speed.
        val s = _state.value
        if (s.status == Status.SPEAKING && engineReady) {
            val offset = currentResumePoint(s.position)
            session++
            halt()
            speakFrom(s.position, offset)
        }
    }

    /**
     * Reads on in language [lang] (a voice id) at its own speed, from the current
     * sentence, and remembers the choice for this source (feed or website).
     */
    fun setLanguage(lang: String) {
        val s = _state.value
        if (!s.isActive || lang == s.language || TtsLanguages.byId(lang) == null) return
        sourceKey?.let { prefs.edit().putString(KEY_LANG_PREFIX + it, lang).apply() }
        locale = localeFor(lang)
        _rate.value = rateFor(lang)
        _state.update { it.copy(language = lang) }
        retime()
        when (s.status) {
            Status.SPEAKING -> if (engineReady) {
                val offset = currentResumePoint(s.position)
                session++
                halt()
                speakFrom(s.position, offset)
            }
            // Paused or starting: the new locale applies when speech (re)starts.
            Status.PAUSED, Status.PREPARING, Status.IDLE -> Unit
        }
    }

    private fun localeFor(lang: String): Locale = TtsLanguages.byId(lang)?.locale ?: Locale.US

    /**
     * The languages to choose from: those turned on that have a voice on this phone
     * (all turned on while that isn't known yet), in [TtsLanguages.ALL] order.
     */
    fun readingLanguages(): List<String> {
        val on = enabledLanguages()
        val known = _voices.value
        val usable = TtsLanguages.ALL.map { it.id }.filter { it in on && (known == null || it in known) }
        return usable.ifEmpty { TtsLanguages.ALL.map { it.id }.filter { it in on }.ifEmpty { listOf("en") } }
    }

    /** The language of [text] among those to choose from (a base code like "pt"), or null. */
    fun guessLanguage(text: String): String? {
        val bases = readingLanguages().map { it.substringBefore('-') }.toSet()
        return bases.singleOrNull() ?: LanguageGuess.guess(text, bases)
    }

    /** Asks the speech engine which voices this phone has (result in [voices]). */
    fun checkVoices() {
        if (engineReady) updateVoices() else startEngine()
        if (!_state.value.isActive) releaseLater()
    }

    private fun updateVoices() {
        val engine = tts ?: return
        // Installed voices only: engines also list voices they'd still have to download.
        val installed = try {
            engine.voices.orEmpty()
                .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                .map { it.locale }
        } catch (e: Exception) {
            null
        }
        _voices.value = TtsLanguages.ALL.filter { lang ->
            if (installed != null) {
                installed.any { v ->
                    v.language == lang.locale.language && (!lang.needsCountry || v.country == lang.locale.country)
                }
            } else {
                // No voice list from this engine: ask per language instead.
                val result = try {
                    engine.isLanguageAvailable(lang.locale)
                } catch (e: Exception) {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                result >= if (lang.needsCountry) TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_AVAILABLE
            }
        }.map { it.id }.toSet()
        Log.d(TAG, "Voices on this phone: ${_voices.value}")
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun withEngine(action: () -> Unit) {
        handler.removeCallbacks(releaseEngine)
        val engine = tts
        if (engine != null && engineReady) {
            action()
            return
        }
        pendingStart = action
        if (engine != null) return // still initializing
        startEngine()
    }

    /** Creates the engine (once); runs [pendingStart] when it's ready. */
    private fun startEngine() {
        if (tts != null) return
        var created: TextToSpeech? = null
        created = TextToSpeech(appContext) { status ->
            // Released before it finished starting: a newer engine (or none) is in use.
            if (tts !== created) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                engineReady = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                tts?.setOnUtteranceProgressListener(listener)
                updateVoices()
                pendingStart?.invoke()
                pendingStart = null
            } else {
                tts = null
                pendingStart = null
                fail("Text-to-speech isn't available on this device")
            }
        }
        tts = created
    }

    private fun currentResumePoint(index: Int): Int =
        chunks.getOrNull(index)?.let { SpeechText.resumePoint(it, spokenOffset) } ?: 0

    /** Queues chunk [index] from character [offset], then all following chunks. */
    private fun speakFrom(index: Int, offset: Int = 0) {
        val engine = tts ?: return
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val name = TtsLanguages.byId(_state.value.language)?.name
                ?: locale.getDisplayLanguage(Locale.ENGLISH)
            fail("No $name voice installed. Add one in Android Settings › Text-to-speech.")
            return
        }
        engine.setSpeechRate(_rate.value)
        val run = session
        // Nothing left in this chunk (interrupted on its last word): start at the next.
        var first = index
        var start = offset
        if (chunks.getOrNull(first)?.substring(start.coerceAtMost(chunks[first].length))?.isBlank() == true) {
            first++
            start = 0
        }
        if (first >= chunks.size) {
            session++
            _state.value = State()
            releaseLater()
            return
        }
        spokenOffset = start
        Log.d(TAG, "Reading part ${first + 1}/${chunks.size} from character $start of ${chunks[first].length}")
        // Pieces of a few sentences (the first one short, so the voice starts soon). The
        // engine writes them to files and [audio] plays them as one stream, with a short
        // silence first and between them, so the output never stops mid-article.
        val parts = (first until chunks.size).flatMap { i ->
            val text = chunks[i]
            val starts = SpeechText.pieceStarts(text, if (i == first) start else 0, FIRST_PIECE, PIECE)
            val quotes = SpeechText.quotes(text)
            starts.flatMapIndexed { j, from ->
                val end = starts.getOrElse(j + 1) { text.length }
                SpeechText.splitAtQuotes(from, end, quotes).map { (s, e, quoted) ->
                    Run(i, s, text.substring(s, e), quoted)
                }
            }
        }.filter { it.text.isNotBlank() }.let(::withQuoteVoice)
        if (parts.isEmpty()) {
            finished()
            return
        }
        engine.stop() // drops anything an earlier run still had queued
        audio.start(run, parts) { part, file ->
            // The engine takes the pitch with each request, so quotes can have their own.
            engine.setPitch(part.pitch)
            engine.synthesizeToFile(SpeechText.forVoice(part.text), null, file, part.id(run)) == TextToSpeech.SUCCESS
        }
        _state.update { at(it.copy(status = Status.SPEAKING), first, start) }
    }

    /** Text of chunk [index] from character [from], all quoted or all not. */
    private data class Run(val index: Int, val from: Int, val text: String, val quoted: Boolean)

    /**
     * [runs] as parts for the engine. Quotes are read a little higher ([QUOTE_PITCH]),
     * with a short pause ([QUOTE_PAUSE_MS]) before and after them, so they stand out
     * from the text around them as when a person reads aloud.
     */
    private fun withQuoteVoice(runs: List<Run>): List<SpeechAudio.Part> =
        runs.mapIndexed { k, r ->
            val nextQuoted = runs.getOrNull(k + 1)?.quoted == true
            SpeechAudio.Part(
                r.index, r.from, r.text,
                pauseAfterMs = if (r.quoted || nextQuoted) QUOTE_PAUSE_MS else 0L,
                pitch = if (r.quoted) QUOTE_PITCH else 1f,
            )
        }

    /** [s] positioned at character [offset] of chunk [index]. */
    private fun at(s: State, index: Int, offset: Int): State {
        val paragraph = chunkParagraph.getOrElse(index) { 0 }
        val inParagraph = chunkStart.getOrElse(index) { 0 } + offset
        val progress = (inParagraph.toFloat() / paragraphLength.getOrElse(paragraph) { 1 }).coerceIn(0f, 1f)
        return s.copy(
            position = index, paragraph = paragraph, paragraphProgress = progress,
            minutesLeft = minutesLeft(s.language, index, offset),
        )
    }

    /** Works out the time left again, after the speed, voice or measured pace changed. */
    private fun retime() {
        _state.update { s ->
            if (!s.isActive) return@update s
            val offset = if (s.status == Status.PAUSED) resumeOffset else spokenOffset
            s.copy(minutesLeft = minutesLeft(s.language, s.position, offset))
        }
    }

    /** Minutes to read on from character [offset] of chunk [index] to the end. */
    private fun minutesLeft(lang: String, index: Int, offset: Int): Int {
        val left = (chunks.getOrNull(index)?.length ?: 0) - offset + charsAfter.getOrElse(index) { 0 }
        return timeLeft.minutes(lang, left, _rate.value)
    }

    private fun fail(message: String) {
        session++
        halt()
        _state.value = State(error = message)
        releaseLater()
    }

    /** Shuts the engine down after [RELEASE_AFTER_MS], unless it's needed again by then. */
    private fun releaseLater() {
        handler.removeCallbacks(releaseEngine)
        handler.postDelayed(releaseEngine, RELEASE_AFTER_MS)
    }

    private fun releaseIfIdle() {
        val status = _state.value.status
        if (status == Status.SPEAKING || status == Status.PREPARING || pendingStart != null) return
        val engine = tts ?: return
        session++ // nothing from the old engine should act after this
        tts = null
        engineReady = false
        try {
            engine.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Speech engine shutdown failed", e)
        }
        Log.d(TAG, "Released the speech engine")
    }

    private companion object {
        const val TAG = "ArticleSpeaker"
        const val PREFS = "speech"
        const val KEY_RATE = "rate"
        const val KEY_LANG_PREFIX = "lang:"
        /** How long the engine is kept after reading stops, for a quick resume. */
        const val RELEASE_AFTER_MS = 60_000L
        /** Characters in the first piece made into audio after a (re)start, and in the others. */
        const val FIRST_PIECE = 1
        const val PIECE = 400
        /** The voice's pitch for quoted words (1 = normal). */
        const val QUOTE_PITCH = 1.2f
        /** Silence before and after a quote, in ms. */
        const val QUOTE_PAUSE_MS = 200L
    }

    /** The engine writing pieces to files: passed on to [audio], which plays them. */
    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
            audio.began(utteranceId, sampleRateInHz)
        }

        /** Text[start, end) of this piece is at audio frame [frame]. */
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            audio.word(utteranceId, start, frame)
        }

        override fun onDone(utteranceId: String?) {
            audio.written(utteranceId)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            audio.error(utteranceId, "Text-to-speech stopped with an error")
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            audio.error(utteranceId, "Text-to-speech stopped with an error ($errorCode)")
        }
    }
}
