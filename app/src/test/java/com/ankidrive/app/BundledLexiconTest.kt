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

    private val bundled = BundledLexicon.parse(File("src/main/assets/pronunciations.tsv").readText(Charsets.UTF_8))

    @Test
    fun `bundled asset covers terms from real primary exam cards`() {
        assertTrue("got ${bundled.size}", bundled.size >= 1800)
        for (word in listOf("azygos", "coccyx", "Bezold", "tranexamic", "suprachiasmatic", "arrhythmias", "Bötzinger", "propofol's")) {
            assertTrue("missing $word", bundled.lookup(word) != null)
        }
        assertEquals(
            "Which vay-zoh-pres-uh is preferred in the obstetric patient?",
            MedicalTextCleaner.cleanForSpeech(
                "Which vasopressor is preferred in the obstetric patient?",
                PronunciationDictionary.EMPTY, bundled, BundledLexicon.Mode.RESPELLED
            )
        )
    }

    @Test
    fun `a possessive is one word and the longer entry wins`() {
        val spoken = MedicalTextCleaner.cleanForSpeech(
            "What is amiodarone's half-life?", PronunciationDictionary.EMPTY, bundled, BundledLexicon.Mode.PHONETIC
        )
        assertTrue(spoken, spoken.contains(PhoneticMarkup.START + "amiodarone's" + PhoneticMarkup.SEP))
    }

    @Test
    fun `Lundberg ends with a hard g in every mode`() {
        fun say(mode: BundledLexicon.Mode, fixes: String = "") = MedicalTextCleaner.cleanForSpeech(
            "Lundberg A waves and Lundberg's azygos paper", PronunciationDictionary.parse(fixes), bundled, mode
        )
        assertEquals("lund-berg A waves and lund-bergz azygos paper", say(BundledLexicon.Mode.OFF))
        assertTrue(say(BundledLexicon.Mode.RESPELLED).startsWith("lund-berg A waves and lund-bergz "))
        assertTrue(say(BundledLexicon.Mode.PHONETIC).startsWith(PhoneticMarkup.mark("Lundberg", "ˈlʌnd.bɜːɡ")))
        assertTrue(say(BundledLexicon.Mode.OFF, "Lundberg = lund burg").startsWith("lund burg A waves"))
    }

    @Test
    fun `user fixes beat the new bundled terms`() {
        assertEquals(
            "Anatomy of the ay zye gus vein",
            MedicalTextCleaner.cleanForSpeech(
                "Anatomy of the azygos vein", PronunciationDictionary.parse("azygos = ay zye gus"), bundled,
                BundledLexicon.Mode.RESPELLED
            )
        )
    }

    @Test
    fun `bundled terms are unique and have only known IPA symbols`() {
        val known = "ˈˌ.ːabdefhijklmnopstuvwzæðŋɐɑɒɔəɚɜɝɛɡɪɹʃʊʌʒθ".toSet()
        val lines = File("src/main/assets/pronunciations.tsv").readLines(Charsets.UTF_8)
            .filterNot { it.startsWith("#") || it.isBlank() }.map { it.split('\t') }
        assertEquals(lines.size, lines.map { it[0].lowercase() }.toSet().size)
        for (l in lines) {
            assertEquals("columns in $l", 4, l.size)
            assertTrue("unknown IPA symbol in $l", l[1].all { it in known })
            assertTrue("no respelling in $l", l[2].isNotBlank())
        }
    }

    @Test
    fun `bundled terms use Australian, not American, sounds`() {
        val vowels = "iɪɛæaɑɒɔʊuʌəɜe"
        // American vowels, short "ah", and an r that isn't followed by a vowel or "y".
        val american = Regex("oʊ|ɚ|ɝ|ɑ(?!ː)|ɹ(?![${vowels}j.ˈˌ])|ɹ[.ˈˌ](?![${vowels}j])")
        for (line in File("src/main/assets/pronunciations.tsv").readLines(Charsets.UTF_8).filterNot { it.startsWith("#") || it.isBlank() }) {
            assertFalse("American sound in: $line", american.containsMatchIn(line.split('\t')[1]))
        }
        assertEquals("ˌɒk.siˈtəʊ.sɪn", bundled.lookup("oxytocin")!!.ipa)
        assertEquals("ˌpæɹ.əˈsiː.tə.mɒl", bundled.lookup("paracetamol")!!.ipa)
        assertEquals("mɪˈdæz.ə.læm", bundled.lookup("midazolam")!!.ipa)
    }
}
