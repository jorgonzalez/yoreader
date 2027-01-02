package com.yoreader.app.tts

import java.util.Locale

/** Text preparation for read-aloud: chunking and where to resume. */
object SpeechText {

    /**
     * Spanish titles before a name, written short, and said in full for a Spanish voice:
     * the voice paused at their dot ("la Sra. García").
     */
    private val SPANISH_TITLES = mapOf(
        "Sr" to "señor", "Sra" to "señora", "Srta" to "señorita", "Sres" to "señores",
        "Srs" to "señores", "Sras" to "señoras", "Dr" to "doctor", "Dra" to "doctora",
        "Dres" to "doctores", "Dña" to "doña", "Ud" to "usted", "Uds" to "ustedes",
        "Vd" to "usted", "Vds" to "ustedes", "Prof" to "profesor", "Profa" to "profesora",
        "Excmo" to "excelentísimo", "Excma" to "excelentísima", "Ilmo" to "ilustrísimo",
        "Ilma" to "ilustrísima", "Gral" to "general", "Pdte" to "presidente", "Pdta" to "presidenta",
    )

    /** Abbreviated titles whose dot doesn't end a sentence: the Spanish ones and English "Mr.", "Mrs.", "Ms.". */
    private val TITLES = SPANISH_TITLES.keys + listOf("Mr", "Mrs", "Ms")

    /** A Spanish title and its dot, before a space. */
    private val SPANISH_TITLE = Regex("(?<![\\p{L}\\p{N}])(${SPANISH_TITLES.keys.joinToString("|")})\\.(?=\\s)")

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
     *   with a capital, so the dot belongs to an abbreviation,
     * - after a title before a name ("la Sra. García", "Mr. Smith", [TITLES]).
     */
    private val SENTENCE_END = Regex(
        "(?<=[.!?…»”\"])(?<!(?:^|[^\\p{L}\\p{N}])\\p{Lu}\\.)" +
            "(?<!(?<![\\p{L}\\p{N}])(?:${TITLES.joinToString("|")})\\.)" +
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
     * For a Spanish voice ([language] "es…"), three-letter ones made of consonant, vowel,
     * consonant ("PAC", "NIF", "VOX") become a word with an accent ("Pác"), or the voice
     * takes them for English; [SPANISH_SPELLED] ("SOS", "PIB"), "VIH" and Roman numerals
     * ("XIV") stay as they are.
     * Three-letter ones made of vowel, consonant, vowel ("UCO", "IVA", "UCI") become
     * "Uco", "Iva", "Uci", except "USA", which stays spelled.
     * A singular the Spanish voice would skip after a number gets a capital ([SKIPPED_NOUN]).
     * The dot after an initial ("George W. Bush") is dropped, so there's no pause there,
     * and "[...]" / "(…)" marks of cut text are left out.
     */
    fun forVoice(text: String, language: String = ""): String {
        var out = CAPS_WORD.replace(text) { m ->
            val w = m.value
            if (sayable(w)) w[0] + w.substring(1).lowercase() else w
        }
        if (language.substringBefore('-') == "es") {
            out = SPANISH_SHORT_WORD.replace(out) { m ->
                val w = m.value
                if (w in SPANISH_SPELLED || w.all { it in ROMAN }) w else withSpanishAccent(w[0] + w.substring(1).lowercase())
            }
            out = SPANISH_VOWEL_WORD.replace(out) { m ->
                val w = m.value
                if (w == "USA") w else w[0] + w.substring(1).lowercase()
            }
            out = SKIPPED_NOUN.replace(out) { m ->
                val (number, space, noun) = m.destructured
                if (number == "1") m.value else number + space + noun.replaceFirstChar { it.uppercaseChar() }
            }
        }
        return out.replace(INITIAL_DOT, " ").replace(CUT_MARK) { " ".repeat(it.value.length) }
    }

    /**
     * A number and a singular noun that Google's Spanish voices leave out, both of them,
     * without a word: "más de 10 año criticando" (a typo for "años") was read "más de
     * criticando". With a capital ("10 Año") they're said as written. "1 año" is fine,
     * as are other nouns tried ("10 mes", "10 metro").
     */
    private val SKIPPED_NOUN = Regex("(?<![\\p{L}\\p{N}.,])(\\d+(?:[.,]\\d+)*)([\\s\\u00A0]+)(año|día|kilómetro|hectárea)(?![\\p{L}\\p{N}])")

    /**
     * A Spanish three-letter acronym read as a word: consonant, vowel, consonant, not a
     * silent H ("PAC", not "VIH"). From yolibro #81.
     */
    private val SPANISH_SHORT_WORD = Regex("(?<![\\p{L}\\p{N}])[B-DF-HJ-NP-TV-Z][AEIOU][B-DF-GJ-NP-TV-Z](?![\\p{L}\\p{N}])")

    /**
     * A Spanish three-letter acronym read as a word: vowel, consonant, vowel ("UCO",
     * "IVA", "ONU"). Ending in a vowel, the stress falls on the first one, as said.
     */
    private val SPANISH_VOWEL_WORD = Regex("(?<![\\p{L}\\p{N}])[AEIOU][B-DF-GJ-NP-TV-Z][AEIOU](?![\\p{L}\\p{N}])")

    /**
     * Spanish acronyms said as a word that the rules above can't tell from spelled ones,
     * respelled the way they sound: "CSIC" is "ce-sic".
     */
    private val SPANISH_ACRONYMS = mapOf("CSIC" to "Cesic")

    private val SPANISH_ACRONYM = Regex("(?<![\\p{L}\\p{N}])(${SPANISH_ACRONYMS.keys.joinToString("|")})(?![\\p{L}\\p{N}])")

    /**
     * Words starting with "hach" ("hacha", "hachazos"), whose h the Spanish voice says
     * like a j ("jachazos"), as it rightly does in "hachís". Not "hachís" and its forms.
     */
    private val SPANISH_HACH = Regex("(?<![\\p{L}\\p{N}])[Hh](?=[Aa][Cc][Hh])(?![Aa][Cc][Hh][IiÍí][Ss])(?=\\p{L}+(?![\\p{L}\\p{N}]))")

    /**
     * Respellings for a Spanish voice, as ranges of [text] and their replacement:
     * [SPANISH_ACRONYMS], titles said in full ([SPANISH_TITLES]: "Sra." → "señora",
     * "Señora" at the start of a sentence), and the silent h of [SPANISH_HACH] left out ("Hachazos" →
     * "Achazos").
     */
    private fun spanishRespellings(text: String, language: String): List<Pair<IntRange, String>> {
        if (language.substringBefore('-') != "es") return emptyList()
        val acronyms = SPANISH_ACRONYM.findAll(text).map { it.range to SPANISH_ACRONYMS.getValue(it.value) }
        val titles = SPANISH_TITLE.findAll(text).map { m ->
            val full = SPANISH_TITLES.getValue(m.groupValues[1])
            m.range to if (m.range.first == 0 || startsSentence(text, m.range.first)) full.replaceFirstChar { it.uppercaseChar() } else full
        }
        val silentH = SPANISH_HACH.findAll(text).map { m ->
            val next = text[m.range.first + 1]
            (m.range.first..m.range.first + 1) to if (m.value == "H") next.uppercase() else next.toString()
        }
        return (acronyms + titles + silentH).toList()
    }

    /** Whether [at] starts a sentence of [text]: only spaces after . ! ? … or a quote before it. */
    private fun startsSentence(text: String, at: Int): Boolean {
        val before = text.substring(0, at).trimEnd()
        return before.isEmpty() || before.last() in ".!?…»”\"¿¡«“"
    }

    /** Consonant, vowel, consonant acronyms that Spanish speakers spell out ("pe-i-be"). */
    private val SPANISH_SPELLED = setOf("SOS", "PIB")

    /** Letters of Roman numerals: "XIV", "XIX", "MIL" are numbers the voice already reads. */
    private const val ROMAN = "IVXLCDM"

    /** [word] with an acute accent on its vowel if it has exactly one ("Pac" → "Pác"). */
    private fun withSpanishAccent(word: String): String {
        val vowels = word.withIndex().filter { it.value in "aeiouAEIOU" }
        if (vowels.size != 1 || word.any { it in "áéíóúÁÉÍÓÚ" }) return word
        val (at, v) = vowels[0]
        val accented = "áéíóúÁÉÍÓÚ"["aeiouAEIOU".indexOf(v)]
        return word.substring(0, at) + accented + word.substring(at + 1)
    }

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
     * [forVoice], with energy units said in words ([unitWords]), Italian names
     * spelled the way they sound ([ItalianNames]) and Spanish respellings
     * ([spanishRespellings]: acronyms said as a word, a silent h), centuries in digits
     * ([centuries]), "AI" and "IA" spelled ([spelledAi]), without the brackets of a changed first letter ([bracketedStarts]), and the way back to [text]'s offsets
     * for the highlight and following.
     */
    fun spoken(text: String, language: String): Spoken =
        respell(
            forVoice(text, language),
            unitWords(text, language) + ItalianNames.respellings(text, language) +
                spanishRespellings(text, language) + centuries(text, language) +
                spelledAi(text, language) + bracketedStarts(text),
        )

    /** "AI" and "IA" (artificial intelligence), on their own: not "AI's" or "AIs", which voices spell. */
    private val AI = Regex("(?<![\\p{L}\\p{N}])(?:AI|IA)(?![\\p{L}\\p{N}]|['’]\\p{L})")

    /** Languages where "ai" is a word ("aiuti ai comuni", "j'ai"), so "AI" may be it in a text all in capitals. */
    private val AI_IS_A_WORD = setOf("it", "fr", "ro", "pt")

    /** A word in capitals just before (or the "J'" of "J'AI") or just after. */
    private val CAPITALS_BEFORE = Regex("(?<!\\p{L})(?:\\p{Lu}{2,}\\s+|J['’])$")
    private val CAPITALS_AFTER = Regex("^\\s+\\p{Lu}{2,}(?!\\p{L})")

    /**
     * Each [AI] of [text] with its letters apart, so it's always spelled: voices said it
     * as a word before a capital ("La IA Claude", "THE AI RACE"), and the English one
     * always did with "IA". Spanish gets "I.A.", said just as the voice spells it (with
     * a space, the letters run together); others get "A I", as the English voice takes
     * the dots before a capital for the end of a sentence.
     */
    private fun spelledAi(text: String, language: String): List<Pair<IntRange, String>> {
        val lang = language.substringBefore('-')
        return AI.findAll(text).filterNot { m ->
            m.value == "AI" && lang in AI_IS_A_WORD &&
                (CAPITALS_BEFORE.containsMatchIn(text.substring(0, m.range.first)) ||
                    CAPITALS_AFTER.containsMatchIn(text.substring(m.range.last + 1)))
        }.map { m ->
            val (a, b) = m.value.toList()
            m.range to if (lang == "es") "$a.$b." else "$a $b"
        }.toList()
    }

    /** A Roman numeral from 1 to 39, as a whole word. */
    private const val CENTURY = "(?<![\\p{L}\\p{N}])(?=[IVX])X{0,3}(?:IX|IV|V?I{0,3})(?![\\p{L}\\p{N}])"

    private val CENTURY_NUMBER = Regex(CENTURY, RegexOption.IGNORE_CASE)

    /** "siglo IX", "siglo VIII al IX", "siglos IX, X y XI"; in small letters too, as pages with small capitals have them. */
    private val SPANISH_CENTURIES = Regex(
        "(?<![\\p{L}\\p{N}])siglo(?:" +
            "s\\s+$CENTURY(?:(?:\\s*[,–—-]\\s*|,?\\s+(?:y|e|o|u|a|al)\\s+)(?:el\\s+)?$CENTURY)*|" +
            "\\s+$CENTURY(?:(?:\\s*[–—-]\\s*|\\s+al\\s+)$CENTURY)?)",
        RegexOption.IGNORE_CASE,
    )

    /** "IX century", "IX and X centuries"; not a lone "I", which is a word. */
    private val ENGLISH_CENTURIES = Regex(
        "(?!I(?![\\p{L}\\p{N}]))$CENTURY(?:(?:\\s*[,–—-]\\s*|,?\\s+(?:and|or|to)\\s+)(?:the\\s+)?$CENTURY)*" +
            "(?=[\\s-]+[Cc]entur(?:y|ies)(?!\\p{L}))",
    )

    /**
     * Roman numerals of centuries in [text] in digits, as ranges of [text] and their
     * replacement: "siglos IX y X" → "siglos 9 y 10", "IX century" → "9th century". The
     * voices know some numerals and read others as letters or a word ("ix"), depending
     * on the words around. Only Spanish and English, the voices this was checked with.
     */
    private fun centuries(text: String, language: String): List<Pair<IntRange, String>> {
        val lang = language.substringBefore('-')
        val found = when (lang) {
            "es" -> SPANISH_CENTURIES
            "en" -> ENGLISH_CENTURIES
            else -> return emptyList()
        }
        return found.findAll(text).flatMap { m ->
            CENTURY_NUMBER.findAll(m.value).map { n ->
                val number = romanValue(n.value)
                val at = m.range.first
                (at + n.range.first..at + n.range.last) to if (lang == "en") englishOrdinal(number) else number.toString()
            }
        }.toList()
    }

    /** The value of a Roman numeral made of I, V and X. */
    private fun romanValue(numeral: String): Int {
        val digits = numeral.uppercase().map { if (it == 'X') 10 else if (it == 'V') 5 else 1 }
        return digits.withIndex().sumOf { (i, d) -> if (d < (digits.getOrNull(i + 1) ?: 0)) -d else d }
    }

    private fun englishOrdinal(n: Int): String = n.toString() + when {
        n in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }

    /**
     * The start of a word in brackets, as quotes mark a letter they changed: "[T]he".
     * Not after a letter or digit, nor on its own: "word[a]" and "[a]" are notes.
     */
    private val BRACKETED_START = Regex("(?<![\\p{L}\\p{N}])\\[(\\p{L}+)\\](?=\\p{L})")

    /** Each [BRACKETED_START] of [text] and its letters alone, so "[T]he" is said "The". */
    private fun bracketedStarts(text: String): List<Pair<IntRange, String>> =
        BRACKETED_START.findAll(text).map { it.range to it.groupValues[1] }.toList()

    /** kWh, MWh, GWh, TWh (any case of k, w, h); kW, MW, GW only after a number. */
    private val ENERGY_UNIT = Regex("(?<![\\p{L}\\p{N}])([kKMGT])([wW][hH]|W)(?![\\p{L}\\p{N}])")

    /** A number just before a unit ("5 ", "2,5", "1\u00A0"), and how it ends. */
    private val NUMBER_BEFORE = Regex("(\\d+(?:[.,]\\d+)?)[\\s\\u00A0]*$")

    /** Per language: the prefixes, then (singular, plural) of watt and of watt hour. */
    private class UnitNames(val prefixes: Map<Char, String>, val watt: Pair<String, String>, val wattHour: Pair<String, String>)

    private val UNIT_NAMES: Map<String, UnitNames> = mapOf(
        "es" to UnitNames(mapOf('k' to "kilo", 'M' to "mega", 'G' to "giga", 'T' to "tera"), "vatio" to "vatios", "vatio hora" to "vatios hora"),
        "en" to UnitNames(mapOf('k' to "kilo", 'M' to "mega", 'G' to "giga", 'T' to "tera"), "watt" to "watts", "watt hour" to "watt hours"),
        "de" to UnitNames(mapOf('k' to "Kilo", 'M' to "Mega", 'G' to "Giga", 'T' to "Tera"), "watt" to "watt", "wattstunde" to "wattstunden"),
        "it" to UnitNames(mapOf('k' to "chilo", 'M' to "mega", 'G' to "giga", 'T' to "tera"), "watt" to "watt", "wattora" to "wattora"),
        "fr" to UnitNames(mapOf('k' to "kilo", 'M' to "méga", 'G' to "giga", 'T' to "téra"), "watt" to "watts", "wattheure" to "wattheures"),
        "pt" to UnitNames(mapOf('k' to "quilo", 'M' to "mega", 'G' to "giga", 'T' to "tera"), "watt" to "watts", "watt-hora" to "watts-hora"),
        "nl" to UnitNames(mapOf('k' to "kilo", 'M' to "mega", 'G' to "giga", 'T' to "tera"), "watt" to "watt", "wattuur" to "wattuur"),
    )

    /**
     * Energy units in [text] said in words in [language] ("KWh" → "kilovatio hora"),
     * as ranges of [text] and their replacement: plural after a number other than 1,
     * singular after 1 or with no number ("el precio del kWh"). Voices spell them
     * otherwise ("K W H"). Languages without names here are left alone.
     */
    private fun unitWords(text: String, language: String): List<Pair<IntRange, String>> {
        val names = UNIT_NAMES[language.substringBefore('-')] ?: return emptyList()
        return ENERGY_UNIT.findAll(text).mapNotNull { m ->
            val prefix = names.prefixes[if (m.groupValues[1] == "K") 'k' else m.groupValues[1][0]] ?: return@mapNotNull null
            val hour = m.groupValues[2].length == 2
            val number = NUMBER_BEFORE.find(text.substring(0, m.range.first))?.groupValues?.get(1)
            if (!hour && (number == null || m.groupValues[1] == "T")) return@mapNotNull null
            val (one, many) = if (hour) names.wattHour else names.watt
            m.range to prefix + if (number == null || number == "1") one else many
        }.toList()
    }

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

    /**
     * The whole pause, in ms, between a piece and the next when one of them is a quote
     * and they're in the same paragraph (the piece before has no pause of its own,
     * [beforePauseMs] 0): [QUOTE_GAP_BEFORE_MS] before a quote, after one
     * [QUOTE_GAP_AFTER_SENTENCE_MS] if it ends a sentence («¿Y si llueve?».) or
     * [QUOTE_GAP_AFTER_MS] if the sentence goes on (“el Breve” porque). Null otherwise.
     * From yolibro #89.
     */
    fun quoteGap(beforeQuoted: Boolean, beforeText: String, beforePauseMs: Long, quoted: Boolean): Long? = when {
        beforePauseMs > 0 || beforeQuoted == quoted -> null
        quoted -> QUOTE_GAP_BEFORE_MS
        QUOTE_ENDS_SENTENCE.containsMatchIn(beforeText) -> QUOTE_GAP_AFTER_SENTENCE_MS
        else -> QUOTE_GAP_AFTER_MS
    }

    const val QUOTE_GAP_BEFORE_MS = 450L
    const val QUOTE_GAP_AFTER_SENTENCE_MS = 620L
    const val QUOTE_GAP_AFTER_MS = 470L

    /** A quote ending its sentence: . ? ! … before or after the closing mark ("pronto».", "llueve?»"). */
    private val QUOTE_ENDS_SENTENCE = Regex("(?:[.?!…][»”\"’)]*|[»”\"’)]+[.?!…])\\s*$")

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
