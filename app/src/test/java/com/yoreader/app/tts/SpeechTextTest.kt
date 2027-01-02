package com.yoreader.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    @Test
    fun guessesSpanishAndEnglish() {
        assertEquals(
            "es",
            SpeechText.guessLanguage(
                "El Gobierno estonio anunció este domingo que ha decidido cerrar la frontera del " +
                    "país báltico con Rusia el 1 de diciembre, después de que se produjera un intento de sabotaje."
            ),
        )
        assertEquals(
            "en",
            SpeechText.guessLanguage(
                "Huawei believes its new battery is more than just a home backup, and the company says " +
                    "that it will be available in the first half of the year for owners of solar panels."
            ),
        )
    }

    @Test
    fun tooLittleTextIsUnknown() {
        assertNull(SpeechText.guessLanguage("Hola mundo"))
        assertNull(SpeechText.guessLanguage(""))
    }

    @Test
    fun shortParagraphsStayWhole() {
        assertEquals(listOf("Uno.", "Dos."), SpeechText.chunks(listOf("Uno.", "Dos.")))
    }

    @Test
    fun longParagraphsSplitAtSentences() {
        val sentence = "Esta es una frase de prueba bastante larga para el lector. "
        val paragraph = sentence.repeat(20).trim()
        val chunks = SpeechText.chunks(listOf(paragraph), maxChars = 200)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 200 })
        assertTrue(chunks.all { it.endsWith(".") }) // cut at sentence ends
        assertEquals(paragraph, chunks.joinToString(" "))
    }

    @Test
    fun hugeSentenceIsSplitAtSpaces() {
        val words = "palabra ".repeat(100).trim()
        val chunks = SpeechText.chunks(listOf(words), maxChars = 100)
        assertTrue(chunks.all { it.length <= 100 })
        assertEquals(words, chunks.joinToString(" "))
    }

    private val text = "Primera frase corta. Segunda frase, que estamos leyendo ahora mismo. Tercera."

    @Test
    fun resumesAtStartOfCurrentSentence() {
        val inSecond = text.indexOf("leyendo")
        assertEquals(text.indexOf("Segunda"), SpeechText.resumePoint(text, inSecond))
    }

    @Test
    fun resumesAtStartWhenInFirstSentence() {
        assertEquals(0, SpeechText.resumePoint(text, text.indexOf("corta")))
        assertEquals(0, SpeechText.resumePoint(text, 0))
    }

    @Test
    fun atSentenceStartStaysThere() {
        val third = text.indexOf("Tercera")
        assertEquals(third, SpeechText.resumePoint(text, third))
    }

    @Test
    fun veryLongSentenceResumesAtCurrentWord() {
        val long = "Inicio. " + "palabra ".repeat(60) + "objetivo y más palabras después"
        val target = long.indexOf("objetivo")
        // Pointing into the middle of the word still goes back to its start.
        assertEquals(target, SpeechText.resumePoint(long, target + 3))
    }

    @Test
    fun outOfRangeOffsetsAreClamped() {
        assertEquals(0, SpeechText.resumePoint(text, -5))
        assertEquals(text.indexOf("Tercera"), SpeechText.resumePoint(text, 10_000))
    }

    @Test
    fun shortSpanishSummaryIsSpanish() {
        // Few function words, but accents give it away (feeds often say en-US anyway).
        assertEquals("es", SpeechText.guessLanguage("¿Turistas que pagan 1.000 euros por noche en Madrid? Son y serán una ínfima minoría"))
        assertEquals("es", SpeechText.guessLanguage("Moscú, la tercera Roma: el invento que justifica casi todo desde el siglo XVI"))
    }

    @Test
    fun englishWithSpanishNamesStaysEnglish() {
        assertEquals(
            "en",
            SpeechText.guessLanguage(
                "José Mourinho said on Sunday that the team will travel to Málaga and Cádiz, " +
                    "and that he is not worried about the results of the last games of the season."
            ),
        )
    }

    @Test
    fun piecesStartShortThenGrowAtSentenceStarts() {
        val text = "One. Two is longer. Three is longer still. Four. Five is the last one here."
        // First piece: one sentence; then pieces of at least 30 characters.
        assertEquals(listOf(0, 5, 43), SpeechText.pieceStarts(text, 0, 1, 30))
        // From the middle of the text: starts there.
        assertEquals(listOf(20, 43), SpeechText.pieceStarts(text, 20, 1, 100).take(2))
        assertEquals(listOf(0), SpeechText.pieceStarts("No breaks at all", 0, 1, 10))
    }

    @Test
    fun sayableCapitalWordsAreNotSpelled() {
        assertEquals(
            "Yaml, the Nato summit, Unesco, Covid-19, the Erte, Nasa.",
            SpeechText.forVoice("YAML, the NATO summit, UNESCO, COVID-19, the ERTE, NASA."),
        )
    }

    @Test
    fun unsayableOrShortCapitalWordsStay() {
        val text = "HTML, HTTPS, PSOE, ASML, RTVE, IEEE, XVIII, USA, FBI and BBVA."
        assertEquals(text, SpeechText.forVoice(text))
        assertEquals("NATOs", SpeechText.forVoice("NATOs"))
    }

    @Test
    fun forVoiceKeepsTheLength() {
        val text = "Los ministros de la OTAN y la UNESCO, según AEMET."
        assertEquals(text.length, SpeechText.forVoice(text).length)
    }

    @Test
    fun initialsDontEndASentence() {
        val text = "George W. Bush met J. R. R. Tolkien fans. Then he left."
        assertEquals(listOf(0, text.indexOf("Then")), SpeechText.sentenceStarts(text))
        assertEquals("George W  Bush met J  R  R  Tolkien fans. Then he left.", SpeechText.forVoice(text))
    }

    @Test
    fun abbreviationsDontEndASentence() {
        val text = "En EE.UU. creen que va bien. En EE. UU. votan y las FF.AA. aprox. un mes. Luego U. S. A. ganó."
        assertEquals(
            listOf(0, text.indexOf("En EE. UU."), text.indexOf("Luego")),
            SpeechText.sentenceStarts(text),
        )
        // A capital after the abbreviation may start a new sentence.
        val end = "Vive en EE.UU. Ahora trabaja."
        assertEquals(listOf(0, end.indexOf("Ahora")), SpeechText.sentenceStarts(end))
    }

    @Test
    fun capitalsBeforeADotStillEndASentence() {
        val text = "It joined the USA. Then NATO."
        assertEquals(listOf(0, text.indexOf("Then")), SpeechText.sentenceStarts(text))
        assertEquals("It joined the USA. Then Nato.", SpeechText.forVoice(text))
    }

    @Test
    fun cutMarksAreNotRead() {
        assertEquals(
            "The plan was approved       and then       \"we go on\"       ",
            SpeechText.forVoice("The plan was approved [...] and then [ … ] \"we go on\" (...) "),
        )
        assertEquals("Wait... and see", SpeechText.forVoice("Wait... and see"))
    }

    @Test
    fun findsQuotes() {
        val text = "Su “total rechazo” a la orden. “No estamos dispuestos a estos atropellos”, apuntan. " +
            "«Es el camino equivocado» y \"lo diremos\". Un “…” vacío y un “abierto"
        val found = SpeechText.quotes(text).map { text.substring(it) }
        assertEquals(
            listOf("“total rechazo”", "“No estamos dispuestos a estos atropellos”,", "«Es el camino equivocado»", "\"lo diremos\"."),
            found,
        )
    }

    @Test
    fun splitsAPieceAtItsQuotes() {
        val text = "Dijo: “no vamos a parar nunca”, y se fue."
        val q = SpeechText.quotes(text)
        val runs = SpeechText.splitAtQuotes(0, text.length, q).map { (s, e, quoted) -> text.substring(s, e) to quoted }
        assertEquals(
            listOf("Dijo: " to false, "“no vamos a parar nunca”," to true, " y se fue." to false),
            runs,
        )
        // A piece that starts inside the quote (e.g. resuming mid-quote) keeps it quoted.
        val from = text.indexOf("parar")
        assertEquals(
            listOf("parar nunca”," to true, " y se fue." to false),
            SpeechText.splitAtQuotes(from, text.length, q).map { (s, e, quoted) -> text.substring(s, e) to quoted },
        )
    }

    @Test
    fun punctuationAfterAQuoteIsNotLeftAlone() {
        // A lone "." after the quote was read out as "punto".
        val text = "Lo llamó “un error”. Luego (“basta”). Y «ya»…"
        val runs = SpeechText.splitAtQuotes(0, text.length, SpeechText.quotes(text)).map { text.substring(it.first, it.second) }
        assertEquals(listOf("Lo llamó ", "“un error”.", " Luego (", "“basta”).", " Y ", "«ya»…"), runs)
    }

    @Test
    fun respelledTextMapsBackToTheTextOnScreen() {
        // From yolibro #83.
        val text = "Uses 5 kWh a day."
        val spoken = SpeechText.respell(text, listOf(7..9 to "kilowatt hours"))
        assertEquals("Uses 5 kilowatt hours a day.", spoken.text)
        assertEquals(5, spoken.original(5)) // "5"
        assertEquals(7, spoken.original(7)) // the respelled word: its start
        assertEquals(7, spoken.original(15))
        assertEquals(text.indexOf("a day"), spoken.original(spoken.text.indexOf("a day")))
        assertEquals(text.length, spoken.original(spoken.text.length))
        assertEquals(text.length, spoken.original(999))
        // Without changes: the same offsets.
        val same = SpeechText.spoken("Plain text.", "en")
        assertEquals("Plain text.", same.text)
        assertEquals(6, same.original(6))
    }

    @Test
    fun aFullStopBeforeALowercaseWordDoesNotEndTheSentence() {
        // yolibro #80; yoreader already had it. (Unlike yolibro, "U.S. It" doesn't end a
        // sentence here: "S." before a capital is taken for an initial, as in "George W. Bush".)
        val text = "The U.S. government said no. It was 9 a.m. and late... but fine. Then it ended."
        assertEquals(listOf(0, text.indexOf("It"), text.indexOf("Then")), SpeechText.sentenceStarts(text))
        assertEquals(listOf(0, text.indexOf("It")), SpeechText.pieceStarts(text, 0, 1, 400))
    }

    @Test
    fun energyUnitsAreSaidInWords() {
        // From yolibro #84.
        assertEquals(
            "El precio del kilovatio hora: 1 kilovatio hora, 250 kilovatios hora, 3,5 megavatios hora y 40 kilovatios.",
            SpeechText.spoken("El precio del KWh: 1 kWh, 250 kWh, 3,5 MWh y 40 kW.", "es").text,
        )
        assertEquals("a 2 gigawatt hours plant, 1 kilowatt hour", SpeechText.spoken("a 2 GWh plant, 1 kWh", "en-GB").text)
        assertEquals("100 Kilowattstunden, 5 Kilowatt", SpeechText.spoken("100 kWh, 5 kW", "de").text)
        assertEquals("10 chilowattora", SpeechText.spoken("10 kWh", "it").text)
        assertEquals("5 quilowatts-hora", SpeechText.spoken("5 kWh", "pt-BR").text)
        // A lone kW, or a unit inside a word, isn't changed; nor are languages without names here.
        assertEquals("the kW key, okWh", SpeechText.spoken("the kW key, okWh", "en").text)
        assertEquals("5 kWh", SpeechText.spoken("5 kWh", "tr").text)
        // Places still point at the unit on screen.
        val text = "Son 5 KWh al día."
        val spoken = SpeechText.spoken(text, "es")
        assertEquals(text.indexOf("KWh"), spoken.original(spoken.text.indexOf("kilovatios")))
        assertEquals(text.indexOf("al día"), spoken.original(spoken.text.indexOf("al día")))
    }

    @Test
    fun spanishThreeLetterAcronymsMadeLikeAWordAreSaid() {
        // From yolibro #81.
        assertEquals(
            "La Pác, el PIB, el Níf, la USA, el VIH, un SOS, la Onu y la DGT.",
            SpeechText.spoken("La PAC, el PIB, el NIF, la USA, el VIH, un SOS, la ONU y la DGT.", "es").text,
        )
        // Roman numerals stay numbers; same length, so offsets don't move.
        assertEquals("Luis XIV, siglo XIX, Vóx.", SpeechText.forVoice("Luis XIV, siglo XIX, VOX.", "es-ES"))
        // Vowel, consonant, vowel; and the CSIC, respelled.
        val text = "La Cúp, la Uco, el Cesic, el Iva, la Uci y la OMS."
        val spoken = SpeechText.spoken("La CUP, la UCO, el CSIC, el IVA, la UCI y la OMS.", "es")
        assertEquals(text, spoken.text)
        assertEquals("La CUP, la UCO, el ".length, spoken.original(spoken.text.indexOf("Cesic")))
        assertEquals("La CUP, la UCO, el CSIC, el ".length, spoken.original(spoken.text.indexOf("Iva")))
        // Other languages keep spelling them ("the PAC").
        assertEquals("the PAC and the GOP", SpeechText.spoken("the PAC and the GOP", "en").text)
        assertEquals("the UCO and the CSIC", SpeechText.spoken("the UCO and the CSIC", "en").text)
    }

    @Test
    fun spanishHachIsSaidWithASilentH() {
        val text = "Hachazos, a hachazos con el hacha; HACHA. El hachís no."
        val spoken = SpeechText.spoken(text, "es")
        assertEquals("Achazos, a achazos con el acha; Acha. El hachís no.", spoken.text)
        assertEquals(text.indexOf("hacha;"), spoken.original(spoken.text.indexOf("acha;")))
        assertEquals(text.indexOf("El hachís"), spoken.original(spoken.text.indexOf("El hachís")))
        // Other languages, and words with "hach" inside, are left alone.
        assertEquals("the hachazos", SpeechText.spoken("the hachazos", "en").text)
        assertEquals("muchacha", SpeechText.spoken("muchacha", "es").text)
    }

    @Test
    fun pausesAroundQuotesInsideAParagraph() {
        // From yolibro #89.
        val before = SpeechText.QUOTE_GAP_BEFORE_MS
        val sentence = SpeechText.QUOTE_GAP_AFTER_SENTENCE_MS
        val goesOn = SpeechText.QUOTE_GAP_AFTER_MS
        // Before a quote.
        assertEquals(before, SpeechText.quoteGap(false, "y preguntó: ", 0, true))
        // After one that ends a sentence, whatever the punctuation; after one inside a sentence.
        assertEquals(sentence, SpeechText.quoteGap(true, "«Mañana salimos, así que dormid pronto».", 0, false))
        assertEquals(sentence, SpeechText.quoteGap(true, "«¿Y si llueve?».", 0, false))
        assertEquals(sentence, SpeechText.quoteGap(true, "“Run!” ", 0, false))
        assertEquals(goesOn, SpeechText.quoteGap(true, "“el Breve”", 0, false))
        // A paragraph's own pause, or two pieces of the same kind: no exact gap.
        assertEquals(null, SpeechText.quoteGap(false, "dijo: ", 800, true))
        assertEquals(null, SpeechText.quoteGap(false, "Uno. ", 0, false))
    }

    @Test
    fun titlesDontEndASentenceAndAreSaidInFull() {
        val text = "Habló la Sra. García con el Dr. Pérez. Sr. López, ¿y Ud. qué dice? Mr. Smith llegó."
        // Only the real sentence ends cut the text into pieces.
        assertEquals(
            listOf(0, text.indexOf("Sr. López"), text.indexOf("Mr. Smith")),
            SpeechText.sentenceStarts(text),
        )
        val spoken = SpeechText.spoken(text, "es")
        assertEquals(
            "Habló la señora García con el doctor Pérez. Señor López, ¿y usted qué dice? Mr. Smith llegó.",
            spoken.text,
        )
        assertEquals(text.indexOf("García"), spoken.original(spoken.text.indexOf("García")))
        // Other voices get them as written; "Sr." at the end of the text stays too.
        assertEquals("la Sra. García", SpeechText.spoken("la Sra. García", "en").text)
        assertEquals("el Sr.", SpeechText.spoken("el Sr.", "es").text)
    }

    @Test
    fun romanNumeralsOfCenturiesAreSaidAsNumbers() {
        fun es(text: String) = SpeechText.spoken(text, "es-ES").text
        assertEquals("Los siglos 9 y 10.", es("Los siglos IX y X."))
        assertEquals("los siglos 4, 5 y 6; siglos 19-20", es("los siglos IV, V y VI; siglos XIX-XX"))
        assertEquals("Del siglo 8 al 9, el siglo 1 a. C. y el Siglo 21.", es("Del siglo VIII al IX, el siglo I a. C. y el SIGLO XXI."))
        // In small letters, as pages with small capitals have them.
        assertEquals("el siglo 9 y el siglo 14", es("el siglo ix y el siglo xiv"))
        // Not initials after a century, other words, nor numerals elsewhere.
        for (same in listOf("En el siglo pasado, Alfonso IX.", "un siglo y medio", "siglo viejo", "El siglo, IX")) {
            assertEquals(same, es(same))
        }
        assertEquals("En el siglo 20, V  S  Naipaul", es("En el siglo XX, V. S. Naipaul"))

        fun en(text: String) = SpeechText.spoken(text, "en-US").text
        assertEquals("the 9th century", en("the IX century"))
        assertEquals("the 1st, 2nd and 3rd centuries", en("the 1st, II and III centuries"))
        assertEquals("the 11th to the 21st centuries", en("the XI to the XXI centuries"))
        assertEquals("a 12th-century church", en("a XII-century church"))
        assertEquals("Am I century old? Louis IX.", en("Am I century old? Louis IX."))

        // Other languages are left alone, and offsets lead back to the text on screen.
        assertEquals("IX secolo", SpeechText.spoken("IX secolo", "it").text)
        val text = "Los siglos VIII y IX fueron así."
        val spoken = SpeechText.spoken(text, "es")
        assertEquals(text.indexOf("IX"), spoken.original(spoken.text.indexOf("9")))
        assertEquals(text.indexOf("fueron"), spoken.original(spoken.text.indexOf("fueron")))
    }

    @Test
    fun artificialIntelligenceIsSpelled() {
        val text = "La IA Claude, una AI (IA)."
        val spoken = SpeechText.spoken(text, "es-ES")
        assertEquals("La I.A. Claude, una A.I. (I.A.).", spoken.text)
        assertEquals(text.indexOf("Claude"), spoken.original(spoken.text.indexOf("Claude")))
        assertEquals("THE A I Race, an A I-based tool, I A", SpeechText.spoken("THE AI RACE, an AI-based tool, IA", "en-US").text)
        // Already spelled, or other words.
        for (same in listOf("AI's future, AIs", "OpenAI, AI4, Ia, ia, MIA")) {
            assertEquals(same, SpeechText.spoken(same, "en").text)
        }
        // In capitals, "AI" can be a word in Italian or French.
        assertEquals("Fondi AI Comuni", SpeechText.spoken("FONDI AI COMUNI", "it").text)
        assertEquals("J'AI VU", SpeechText.spoken("J'AI VU", "fr").text)
        assertEquals("L'A I generativa", SpeechText.spoken("L'AI generativa", "it").text)
    }

    @Test
    fun aNumberTheSpanishVoiceSkipsIsSaid() {
        // forococheselectricos.com: "más de 10 año" (sic) was left out by the voice.
        assertEquals("Llevamos más de 10 Año criticando", SpeechText.spoken("Llevamos más de 10 año criticando", "es").text)
        assertEquals("2,5 Kilómetro, 1.000\u00A0Día y 21 Hectárea", SpeechText.forVoice("2,5 kilómetro, 1.000\u00A0día y 21 hectárea", "es-ES"))
        // What the voice says right, and other languages, stay.
        for (same in listOf("1 año", "10 años", "10 mes", "el año", "10, año")) {
            assertEquals(same, SpeechText.forVoice(same, "es"))
        }
        assertEquals("10 año", SpeechText.forVoice("10 año", "pt-BR"))
    }

    @Test
    fun aBracketedFirstLetterIsSaidAsPartOfItsWord() {
        val text = "He wrote: “[T]he sheer size” and [w]e agreed."
        val spoken = SpeechText.spoken(text, "en")
        assertEquals("He wrote: “The sheer size” and we agreed.", spoken.text)
        assertEquals(text.indexOf("[T]he"), spoken.original(spoken.text.indexOf("The")))
        assertEquals(text.indexOf("sheer"), spoken.original(spoken.text.indexOf("sheer")))
        assertEquals("Él dijo", SpeechText.spoken("[É]l dijo", "es").text)
        // Notes and whole words in brackets stay as they are.
        for (t in listOf("a word[a] here", "a word [a] here", "they was [sic] here", "see [1]")) {
            assertEquals(t, SpeechText.spoken(t, "en").text)
        }
    }
}
