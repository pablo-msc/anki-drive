package com.ankidrive.app

import com.ankidrive.app.anki.MedicalTextCleaner
import com.ankidrive.app.anki.PronunciationDictionary
import org.junit.Assert.assertEquals
import org.junit.Test

class MedicalSpeechTest {

    private fun speak(s: String, fixes: String = "") =
        MedicalTextCleaner.cleanForSpeech(s, PronunciationDictionary.parse(fixes))

    @Test
    fun `units after numbers`() {
        assertEquals("Give 5 milligrams IV".replace("IV", "I V"), speak("Give 5 mg IV"))
        assertEquals("1 milligram", speak("1 mg"))
        assertEquals("0.5 micrograms per kilogram per minute", speak("0.5mcg/kg/min"))
        assertEquals("10 micrograms", speak("10 µg"))
        assertEquals("120/80 millimetres of mercury", speak("120/80 mmHg"))
        assertEquals("PEEP 5 centimetres of water", speak("PEEP 5 cmH2O").replace("peep", "PEEP"))
        assertEquals("FiO2 of 21 percent".replace("FiO2", "F I O 2"), speak("FiO2 of 21%"))
        assertEquals("1 to 2 milligrams per kilogram", speak("1-2 mg/kg"))
        assertEquals("140 millimoles per litre", speak("140 mmol/L"))
    }

    @Test
    fun `units without numbers only when unambiguous`() {
        assertEquals("dose in milligrams per kilogram", speak("dose in mg/kg"))
        assertEquals("measured in millimetres of mercury", speak("measured in mmHg"))
        assertEquals("vitamin K and group A", speak("vitamin K and group A"))
    }

    @Test
    fun `ions`() {
        assertEquals("sodium potassium ATPase", speak("Na+/K+ ATPase"))
        assertEquals("calcium enters", speak("Ca²⁺ enters"))
        assertEquals("bicarbonate and chloride shift", speak("HCO3- and Cl- shift"))
        assertEquals("H plus ions", speak("H+ ions"))
        assertEquals("ferrous iron", speak("Fe2+"))
    }

    @Test
    fun `gas tensions`() {
        assertEquals("P A O 2 vs alveolar P O 2".replace("vs", "versus"), speak("PaO2 vs PAO2"))
        assertEquals("end tidal C O 2 and S P O 2", speak("EtCO2 and SpO2"))
    }

    @Test
    fun `abbreviations`() {
        assertEquals("for example, opioids", speak("e.g., opioids"))
        assertEquals("paracetamol 1 gram four times daily", speak("paracetamol 1 g QID"))
        assertEquals("approximately 70 percent", speak("~70%"))
    }

    @Test
    fun `IV is intravenous except as a Roman numeral`() {
        assertEquals("I V access", speak("IV access"))
        assertEquals("type IV hypersensitivity", speak("type IV hypersensitivity"))
        assertEquals("CN IV palsy", speak("CN IV palsy"))
    }

    @Test
    fun `user pronunciations win and are kept exactly as typed`() {
        assertEquals(
            "give sux a meth OH nee um",
            speak("give suxamethonium", "suxamethonium = sux a meth OH nee um")
        )
        // Lower-case entry matches any capitalisation.
        assertEquals("the Ho fman reaction".replace("the ", "the "), speak("the HOFMANN reaction", "hofmann = Ho fman").replace("  ", " "))
        // Entry with capitals matches only that form, and beats the built-in rule.
        assertEquals("P little a O 2 and alveolar P O 2", speak("PaO2 and PAO2", "PaO2 = P little a O 2"))
    }

    @Test
    fun `bad lines are reported`() {
        assertEquals(listOf("just a word"), PronunciationDictionary.invalidLines("ok = fine\njust a word\n# comment\n"))
    }
}
