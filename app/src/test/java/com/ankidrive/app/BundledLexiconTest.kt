package com.ankidrive.app

import com.ankidrive.app.anki.BundledLexicon
import com.ankidrive.app.anki.MedicalTextCleaner
import com.ankidrive.app.anki.PhoneticMarkup
import com.ankidrive.app.anki.PronunciationDictionary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledLexiconTest {

    private val lexicon = BundledLexicon.parse(
        "# comment\n" +
            "sugammadex\tsuːˈɡæm.ə.dɛks\tsoo-gam-uh-deks\tmanual\n" +
            "Trendelenburg\ttrɛnˈdɛl.ən.bɜːɡ\ttren-del-uhn-berg\tmanual\n"
    )

    private fun speak(text: String, mode: BundledLexicon.Mode, fixes: String = "") =
        MedicalTextCleaner.cleanForSpeech(text, PronunciationDictionary.parse(fixes), lexicon, mode)

    @Test
    fun `off leaves words alone`() {
        assertEquals("Give sugammadex", speak("Give sugammadex", BundledLexicon.Mode.OFF))
    }

    @Test
    fun `respelled mode swaps in the respelling, any capitalisation`() {
        assertEquals("Give soo-gam-uh-deks", speak("Give SUGAMMADEX", BundledLexicon.Mode.RESPELLED))
        assertEquals("tren-del-uhn-berg position", speak("Trendelenburg position", BundledLexicon.Mode.RESPELLED))
    }

    @Test
    fun `phonetic mode marks the word with its IPA and builds SSML`() {
        val spoken = speak("Give sugammadex 2 mg/kg", BundledLexicon.Mode.PHONETIC)
        assertEquals("Give " + PhoneticMarkup.mark("sugammadex", "suːˈɡæm.ə.dɛks") + " 2 milligrams per kilogram", spoken)
        assertEquals(
            "<speak>Give <phoneme alphabet=\"ipa\" ph=\"suːˈɡæm.ə.dɛks\">sugammadex</phoneme> 2 milligrams per kilogram</speak>",
            PhoneticMarkup.toSsml(spoken)
        )
        assertEquals("Give sugammadex 2 milligrams per kilogram", PhoneticMarkup.stripToWords(spoken))
    }

    @Test
    fun `ssml escapes the rest of the text`() {
        assertEquals("<speak>A &amp; B &lt; C</speak>", PhoneticMarkup.toSsml("A & B < C"))
    }

    @Test
    fun `user fixes beat the lexicon`() {
        assertEquals("Give sug am a dex", speak("Give sugammadex", BundledLexicon.Mode.RESPELLED, "sugammadex = sug am a dex"))
    }

    @Test
    fun `truncated marks are dropped`() {
        val text = "Give " + PhoneticMarkup.mark("sugammadex", "suːˈɡæm.ə.dɛks")
        assertEquals("Give ", PhoneticMarkup.dropUnfinished(text.dropLast(3)))
        assertEquals(text, PhoneticMarkup.dropUnfinished(text))
    }

    @Test
    fun `bundled asset parses and is clean`() {
        val file = File("src/main/assets/pronunciations.tsv")
        assertTrue("asset missing at ${file.absolutePath}", file.exists())
        val bundled = BundledLexicon.parse(file.readText(Charsets.UTF_8))
        assertTrue("expected 200+ entries, got ${bundled.size}", bundled.size >= 200)
        val propofol = bundled.lookup("Propofol")!!
        assertFalse(propofol.ipa.contains('/'))
        for (line in file.readLines(Charsets.UTF_8).filterNot { it.startsWith("#") || it.isBlank() }) {
            val ipa = line.split('\t')[1]
            // Brackets would be split by the bracket-voice segmenter; quotes/angles would break SSML.
            assertFalse("bad IPA in: $line", ipa.any { it in "()[]/<>\"&" })
        }
    }
}
