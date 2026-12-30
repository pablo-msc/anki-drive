package com.ankidrive.app

import com.ankidrive.app.anki.ExtraSections
import com.ankidrive.app.anki.MedicalTextCleaner
import com.ankidrive.app.anki.SpeechSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtraSectionsTest {

    private val long = "Carbonic anhydrase is in the red cell and not in plasma. ".repeat(12)

    @Test
    fun eachBoldHeadingOfTheOuterListStartsASection() {
        val html = "<p>Three forms:</p><ul><li><b>Bicarbonate</b><ul><li><b>Not</b> a section</li><li>$long</li></ul></li>" +
            "<li>No heading</li>\n<li><strong>Dissolved CO<sub>2</sub>:</strong> Henry's law</li></ul>"
        val sections = ExtraSections.split(html)
        assertEquals(listOf("Bicarbonate", "Dissolved CO2"), sections.map { it.title })
        assertEquals("no text is lost", html, sections.joinToString("") { it.html })
        assertTrue(sections[0].html.startsWith("<p>Three forms") && sections[0].html.contains("No heading"))
    }

    @Test
    fun shortTextOrOneHeadingIsNotDivided() {
        assertEquals(0, ExtraSections.split("<ul><li><b>A</b> one</li><li><b>B</b> two</li></ul>").size)
        assertEquals(0, ExtraSections.split("<ul><li><b>A</b> $long</li><li>$long</li></ul>").size)
        assertEquals(0, ExtraSections.split("<b>A</b> $long").size)
    }

    @Test
    fun headingsListsAndTablesHavePauses() {
        val html = "<li><b>Totals</b><ul><li>Three forms:</li></ul><table><tr><th>Form</th><th>Arterial</th></tr>\n" +
            "<tr><td>Dissolved</td> <td>5%</td></tr></table></li>"
        assertEquals("Totals. Three forms: Form, Arterial. Dissolved, 5 percent.", MedicalTextCleaner.cleanForSpeech(html))
        assertEquals("Form | Arterial", MedicalTextCleaner.cleanForDisplay("<tr><th>Form</th><th>Arterial</th></tr>"))
    }

    @Test
    fun aPictureIsNamed() {
        val html = "Curve <br><img src=\"a.png\"><br><span class=\"cap\" style=\"font-size:13px\">Left: <i>x</i></span> end"
        assertEquals("Curve. See the diagram on your phone. end", MedicalTextCleaner.cleanForSpeech(MedicalTextCleaner.withPicturesNamed(html)))
    }

    @Test
    fun muIsNotMicro() {
        assertEquals("Selective mu agonist", MedicalTextCleaner.cleanForSpeech("Selective µ agonist"))
        assertEquals("mu-opioid receptor", MedicalTextCleaner.cleanForSpeech("μ-opioid receptor"))
        assertEquals("mu 1 receptor", MedicalTextCleaner.cleanForSpeech("µ<sub>1</sub> receptor"))
        assertEquals("approximately −60 millivolts", MedicalTextCleaner.cleanForSpeech("~−60 mV"))
        assertEquals("5 micrograms per kilogram", MedicalTextCleaner.cleanForSpeech("5 µg/kg"))
        assertEquals("microvascular", MedicalTextCleaner.cleanForSpeech("µvascular"))
    }

    @Test
    fun longTextIsCutIntoPiecesAndNothingIsLost() {
        val text = long.repeat(8).trim()
        val pieces = SpeechSegmenter.chunks(text)
        assertTrue(pieces.size > 2 && pieces.all { it.length <= 1500 && it.endsWith(".") })
        assertEquals(text, pieces.joinToString(" "))
        assertEquals(listOf("one"), SpeechSegmenter.chunks("one"))
        assertEquals("a".repeat(3200), SpeechSegmenter.chunks("a".repeat(3200)).joinToString(""))
    }
}
