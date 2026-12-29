package com.ankidrive.app

import com.ankidrive.app.anki.MedicalTextCleaner
import com.ankidrive.app.anki.PronunciationDictionary
import org.junit.Assert.assertEquals
import org.junit.Test

class PowerNotationTest {

    private fun speak(s: String, fixes: String = "") =
        MedicalTextCleaner.cleanForSpeech(s, PronunciationDictionary.parse(fixes))

    private fun show(s: String) = MedicalTextCleaner.cleanForDisplay(s)

    @Test
    fun `speaks positive and negative powers of ten`() {
        assertEquals("10 to the power of 9", speak("10⁹"))
        assertEquals("10 to the power of 12", speak("10¹²"))
        assertEquals("10 to the power of minus 5", speak("10⁻⁵"))
        assertEquals("1.5 times 10 to the power of minus 3", speak("1.5 × 10⁻³"))
        assertEquals("5 times 10 to the power of 6", speak("5x10⁶"))
        assertEquals("10 to the power of minus 7.4", speak("10^-7.4"))
    }

    @Test
    fun `every way to write a power gives the same speech and display`() {
        val forms = listOf(
            "10⁻⁵", "10<sup>-5</sup>", "10<sup>−5</sup>", "10<sup>&minus;5</sup>", "10<sup>&#8722;5</sup>",
            "10<sup>–</sup><sup>5</sup>", "10<sup><b>-5</b></sup>", "<b>10</b><sup>-5</sup>", "10^-5", "10^{-5}", "10^(-5)"
        )
        for (form in forms) {
            assertEquals(form, "10 to the power of minus 5", speak(form))
            assertEquals(form, "10⁻⁵", show(form))
        }
    }

    @Test
    fun `speaks powers of ten with units`() {
        assertEquals("10 to the power of 9 per litre", speak("10⁹/L"))
        assertEquals("10 to the power of 9 per litre", speak("10<sup>9</sup>/L"))
        assertEquals("10 to the power of 9 per litre", speak("10⁹·L⁻¹"))
        assertEquals("10 to the power of 9 per litre", speak("10⁹ L⁻¹"))
        assertEquals("4.0 to 11.0 times 10 to the power of 9 per litre", speak("4.0-11.0 × 10⁹/L"))
        assertEquals("10 to the power of 9 cells per litre", speak("10⁹ cells/L"))
        assertEquals("10 to the power of 6 per millimetre cubed", speak("10⁶/mm³"))
        assertEquals("10 to the power of minus 7 moles per litre", speak("10⁻⁷ mol/L"))
        assertEquals("10 to the power of minus 3 millilitres", speak("10⁻³ mL"))
        assertEquals("WCC (10 to the power of 9 per litre)", speak("WCC (10^9/L)"))
    }

    @Test
    fun `speaks ranges of powers`() {
        assertEquals("10 to the power of minus 5 to 10 to the power of minus 3", speak("10⁻⁵–10⁻³"))
        assertEquals("10 to the power of 3 to 5", speak("10<sup>3-5</sup>"))
    }

    @Test
    fun `speaks unit powers`() {
        assertEquals("1.73 metres squared", speak("1.73 m²"))
        assertEquals("1 metre squared", speak("1 m²"))
        assertEquals("30 kilograms per metre squared", speak("30 kg/m²"))
        assertEquals("1 kilogram per metre squared", speak("1 kg/m²"))
        assertEquals("5 centimetres cubed", speak("5cm^3"))
        assertEquals("9.8 metres per second squared", speak("9.8 m·s⁻²"))
        assertEquals("5 to 10 metres squared", speak("5-10 m²"))
        assertEquals("cells per millimetre cubed", speak("cells/mm³"))
        assertEquals("1,000 metres squared", speak("1,000 m²"))
        assertEquals("rate of 5 per second", speak("rate of 5 s⁻¹"))
        assertEquals("70 kilograms to the power of 0.75", speak("70 kg<sup>0.75</sup>"))
    }

    @Test
    fun `speaks compound units with negative powers`() {
        val expected = "3.5 millilitres per kilogram per minute"
        assertEquals(expected, speak("3.5 mL·kg⁻¹·min⁻¹"))
        assertEquals(expected, speak("3.5 mL kg⁻¹ min⁻¹"))
        assertEquals(expected, speak("3.5 mL.kg<sup>-1</sup>.min<sup>-1</sup>"))
        assertEquals("dyne seconds per centimetre to the power of 5", speak("dyn·s·cm⁻⁵"))
        assertEquals("10 micrograms per kilogram", speak("10 μg·kg⁻¹"))
        assertEquals("50 millilitres per 100 grams per minute", speak("50 mL·100 g⁻¹·min⁻¹"))
        assertEquals("90 millilitres per minute per 1.73 metres squared", speak("90 mL/min/1.73 m²"))
        assertEquals("200 millilitres per centimetre of water", speak("200 mL·cmH₂O⁻¹"))
    }

    @Test
    fun `charges isotopes ordinals and variables are not powers`() {
        assertEquals("calcium", speak("Ca²⁺"))
        assertEquals("sulfate", speak("SO<sub>4</sub><sup>2-</sup>"))
        assertEquals("bicarbonate 24 millimoles per litre", speak("HCO₃⁻ 24 mmol/L"))
        assertEquals("131I", speak("¹³¹I"))
        assertEquals("1st", speak("1<sup>st</sup>"))
        assertEquals("s2", speak("s²"))
        assertEquals("10 to 5", speak("10-5"))
        assertEquals("take 10 / L4", speak("take 10 / L4"))
    }

    @Test
    fun `a pronunciation of the user for the plain form wins`() {
        assertEquals("30 square metres", speak("30 m²", "m2 = square metres"))
    }

    @Test
    fun `very long text with many powers does not fail`() {
        speak("m² s² ".repeat(3000))
        speak("5 mL kg⁻¹ ".repeat(3000))
    }

    @Test
    fun `shows superscripts`() {
        assertEquals("4.0-11.0 × 10⁹/L", show("4.0-11.0 × 10<sup>9</sup>/L"))
        assertEquals("10⁹/L", show("10⁹/L"))
        assertEquals("(10⁹/L)", show("(10^9/L)"))
        assertEquals("30 kg/m²", show("30 kg/m<sup>2</sup>"))
        assertEquals("mL·kg⁻¹·min⁻¹", show("mL·kg<sup>-1</sup>·min<sup>-1</sup>"))
        assertEquals("Ca²⁺", show("Ca<sup>2+</sup>"))
        assertEquals("CO2 and SO4²⁻", show("CO<sub>2</sub> and SO₄²⁻"))
        assertEquals("kg^0.75", show("kg<sup>0.75</sup>"))
        assertEquals("1st", show("1<sup>st</sup>"))
    }
}
