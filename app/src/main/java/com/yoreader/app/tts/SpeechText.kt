package com.yoreader.app.tts

import java.util.Locale

/** Text preparation for read-aloud: chunking and where to resume. */
object SpeechText {

    /**
     * "es" or "en" for [text], or null when it can't tell (see [LanguageGuess], which
     * handles any set of read-aloud languages).
     */
    fun guessLanguage(text: String): String? = LanguageGuess.guess(text, setOf("es", "en"))

    /**
     * Where a sentence ends: after . ! ? … or a closing quote, but not
     * - after an initial ("George W. Bush"),
     * - between the parts of an abbreviation ("EE. UU.", "U. S. A."),
     * - before a lowercase word ("en EE.UU. creen", "aprox. un"): sentences start
     *   with a capital, so the dot belongs to an abbreviation.
     */
    private val SENTENCE_END = Regex(
        "(?<=[.!?…»”\"])(?<!(?:^|[^\\p{L}\\p{N}])\\p{Lu}\\.)" +
            "(?!(?<=(?<![\\p{L}\\p{N}])\\p{Lu}{1,3}\\.)\\s+\\p{Lu}{1,3}\\.(?![\\p{L}\\p{N}]))" +
            "\\s+(?!\\p{Ll})",
    )

    /**
     * The dot of an initial in a name: the "W." of "George W. Bush", each of
     * "J. R. R. Tolkien" (a single capital letter, a dot, then a capital).
     */
    private val INITIAL_DOT = Regex("(?<=(?:^|[^\\p{L}\\p{N}])\\p{Lu})\\.(?=\\s+\\p{Lu})")

    /**
     * Splits paragraphs into speakable chunks of at most [maxChars] (TTS engines cap
     * the input length). Paragraphs stay whole when they fit; longer ones are split at
     * sentence ends, and as a last resort at spaces.
     */
    fun chunks(paragraphs: List<String>, maxChars: Int = 3_000): List<String> {
        val out = mutableListOf<String>()
        for (p in paragraphs) {
            if (p.length <= maxChars) {
                out += p
                continue
            }
            val current = StringBuilder()
            for (sentence in p.split(SENTENCE_END).flatMap { hardSplit(it, maxChars) }) {
                if (current.isNotEmpty() && current.length + 1 + sentence.length > maxChars) {
                    out += current.toString()
                    current.clear()
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence)
            }
            if (current.isNotEmpty()) out += current.toString()
        }
        return out
    }

    /**
     * Where to continue reading [text] after an interruption (speed change, pause) at
     * character [offset]: the start of the sentence being read, so the listener hears
     * it whole; but if that is more than [maxBack] characters back (a very long
     * sentence), the start of the current word instead.
     */
    fun resumePoint(text: String, offset: Int, maxBack: Int = 150): Int {
        val o = offset.coerceIn(0, text.length)
        var sentenceStart = 0
        for (m in SENTENCE_END.findAll(text)) {
            val next = m.range.last + 1
            if (next <= o) sentenceStart = next else break
        }
        if (o - sentenceStart <= maxBack) return sentenceStart
        var word = o
        while (word > 0 && !text[word - 1].isWhitespace()) word--
        return word
    }

    /** Where each sentence of [text] starts, 0 first. */
    fun sentenceStarts(text: String): List<Int> =
        listOf(0) + SENTENCE_END.findAll(text).map { it.range.last + 1 }.filter { it < text.length }.toList()

    /**
     * Where to cut [text], from [from] on, into pieces made into audio one at a time:
     * at sentence starts, each piece at least [size] characters long, except the first,
     * which only needs [firstSize] (short, so listening starts soon). Starts of the
     * pieces, [from] first.
     */
    fun pieceStarts(text: String, from: Int, firstSize: Int, size: Int): List<Int> {
        val out = mutableListOf(from)
        var want = firstSize
        for (start in sentenceStarts(text)) {
            if (start <= from || start - out.last() < want) continue
            out += start
            want = size
        }
        return out
    }

    /**
     * [text] as handed to the voice: the same length (word marks and the highlight
     * use offsets into the original), with small changes so it sounds right. Capital
     * words of 4+ letters that can be said as a word ("YAML", "NATO", "UNESCO") become
     * "Yaml", "Nato", "Unesco", which voices say as a word instead of spelling them;
     * ones that can't ("HTML", "PSOE", "ASML") stay as they are and are spelled.
     * The dot after an initial ("George W. Bush") is dropped, so there's no pause there,
     * and "[...]" / "(…)" marks of cut text are left out.
     */
    fun forVoice(text: String): String =
        CAPS_WORD.replace(text) { m ->
            val w = m.value
            if (sayable(w)) w[0] + w.substring(1).lowercase() else w
        }.replace(INITIAL_DOT, " ").replace(CUT_MARK) { " ".repeat(it.value.length) }

    /**
     * Text as handed to the voice, which may differ in length from the text on screen
     * ("kWh" said in words), and where each of its characters came from there.
     */
    class Spoken internal constructor(val text: String, private val origin: IntArray?) {
        /** The offset in the text on screen of [offset] in [text]; a respelled word maps to its start. */
        fun original(offset: Int): Int = origin?.get(offset.coerceIn(0, text.length)) ?: offset.coerceIn(0, text.length)
    }

    /**
     * [text] as handed to the voice in [language] (a voice id such as "es" or "pt-BR"):
     * [forVoice], and the way back to [text]'s offsets for the highlight and following.
     */
    fun spoken(text: String, language: String): Spoken = respell(forVoice(text), emptyList())

    /**
     * [text] with each range in [changes] replaced by its string (overlaps after the
     * first are skipped), and the offsets back to [text]. Ported from yolibro.
     */
    internal fun respell(text: String, changes: List<Pair<IntRange, String>>): Spoken {
        if (changes.isEmpty()) return Spoken(text, null)
        val out = StringBuilder()
        val origin = ArrayList<Int>(text.length + 1)
        var at = 0
        for ((range, with) in changes.sortedBy { it.first.first }) {
            if (range.first < at) continue
            for (i in at until range.first) { out.append(text[i]); origin += i }
            for (c in with) { out.append(c); origin += range.first }
            at = range.last + 1
        }
        for (i in at until text.length) { out.append(text[i]); origin += i }
        origin += text.length
        return Spoken(out.toString(), origin.toIntArray())
    }

    /** "[...]", "[…]", "(...)": text left out of an excerpt or a quote. */
    private val CUT_MARK = Regex("[\\[(]\\s*(?:\\.{3}|…)\\s*[\\])]")

    private val CAPS_WORD = Regex("(?<![\\p{L}\\p{N}])\\p{Lu}{4,}(?![\\p{L}\\p{N}])")
    private const val VOWELS = "AEIOUÁÉÍÓÚÀÈÌÒÙÂÊÎÔÛÄËÏÖÜY"
    private val ONSETS = setOf(
        "BL", "BR", "CH", "CL", "CR", "DR", "FL", "FR", "GL", "GR", "KR", "PH", "PL", "PR",
        "SC", "SH", "SK", "SL", "SM", "SN", "SP", "ST", "SW", "TH", "TR", "TW", "WH", "WR",
    )

    /** Whether an all-capitals word reads as a word: vowels and consonants mixed, no clumps. */
    private fun sayable(w: String): Boolean {
        val vowel = w.map { it in VOWELS }
        if (vowel.none { it } || vowel.all { it }) return false
        var run = 0
        var last: Boolean? = null
        for (v in vowel) {
            run = if (v == last) run + 1 else 1
            last = v
            if (run >= 3) return false
        }
        val lead = w.takeWhile { it !in VOWELS }
        return lead.length < 2 || lead in ONSETS
    }

    /** Opening quote marks and the mark that closes each. */
    private val QUOTE_PAIRS = mapOf('“' to '”', '«' to '»', '„' to '“', '"' to '"')
    private const val AFTER_QUOTE = ".,;:!?…)]"

    /**
     * Where [text] quotes someone: the ranges from an opening quote mark to its closing
     * one (both included), with at least one word inside. A quote mark left open is ignored.
     * Punctuation right after the closing mark (`”.`, `”,`, `»)`) belongs to the range:
     * left on its own, the voice would say it ("punto").
     */
    fun quotes(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var i = 0
        while (i < text.length) {
            val close = QUOTE_PAIRS[text[i]]
            if (close == null) {
                i++
                continue
            }
            val end = text.indexOf(close, i + 1)
            if (end < 0) {
                i++
                continue
            }
            var last = end
            while (last + 1 < text.length && text[last + 1] in AFTER_QUOTE) last++
            if (text.substring(i + 1, end).any { it.isLetterOrDigit() }) out += i..last
            i = last + 1
        }
        return out
    }

    /**
     * Cuts [from, end) of a text whose quotes are [quotes] into runs that are all
     * quoted or all not: (start, end, quoted) each, in order, none empty.
     */
    fun splitAtQuotes(from: Int, end: Int, quotes: List<IntRange>): List<Triple<Int, Int, Boolean>> {
        val out = mutableListOf<Triple<Int, Int, Boolean>>()
        var at = from
        for (q in quotes) {
            val qs = q.first.coerceAtLeast(from)
            val qe = (q.last + 1).coerceAtMost(end)
            if (qs >= qe) continue
            if (qs > at) out += Triple(at, qs, false)
            out += Triple(qs, qe, true)
            at = qe
        }
        if (at < end) out += Triple(at, end, false)
        return out
    }

    private fun hardSplit(s: String, max: Int): List<String> {
        if (s.length <= max) return listOf(s)
        val parts = mutableListOf<String>()
        var rest = s
        while (rest.length > max) {
            val cut = rest.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
            parts += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) parts += rest
        return parts
    }
}
