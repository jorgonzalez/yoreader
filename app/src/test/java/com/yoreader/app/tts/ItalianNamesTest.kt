package com.yoreader.app.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class ItalianNamesTest {

    @Test
    fun spanishSpellsTheItalianSounds() {
        val names = listOf(
            "Giorgia", "Giuseppe", "Luigi", "Gianluca", "Àngelo", "Giàcomo", "Francesca", "Cèsare",
            "Puccini", "Botticelli", "Gucci", "Michelangelo", "Draghi", "Pinocchio", "Marcello",
        )
        assertEquals(
            listOf(
                "Yorya", "Yuseppe", "Luiyi", "Yanluca", "Ányelo", "Yácomo", "Franchesca", "Chésare",
                "Puchini", "Botticheli", "Guchi", "Miquelanyelo", "Dragui", "Pinoquio", "Marchelo",
            ),
            names.map { ItalianNames.respell(it, "es") },
        )
    }

    @Test
    fun germanSpellsTheItalianSounds() {
        assertEquals(
            listOf("Dschordscha", "Dschowanni", "Luidschi", "Tschesare", "Mikelandschelo", "Frantscheska", "Putschini"),
            listOf("Giorgia", "Giovanni", "Luigi", "Cèsare", "Michelangelo", "Francesca", "Puccini").map { ItalianNames.respell(it, "de") },
        )
    }

    @Test
    fun onlyKnownNamesAsWholeWordsAndOnlyForSomeVoices() {
        val text = "Giorgia y Giorgiana hablan con Sergio y Ángela; Giorgia's."
        val spoken = SpeechText.spoken(text, "es")
        assertEquals("Yorya y Giorgiana hablan con Sergio y Ángela; Yorya's.", spoken.text)
        assertEquals(text.lastIndexOf("Giorgia"), spoken.original(spoken.text.lastIndexOf("Yorya")))
        assertEquals("Giorgia Meloni", SpeechText.spoken("Giorgia Meloni", "en").text)
        assertEquals("Dschordscha Meloni", SpeechText.spoken("Giorgia Meloni", "de-DE").text)
    }
}
