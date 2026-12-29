package com.ankidrive.app

import com.ankidrive.app.anki.MedicalTextCleaner
import com.ankidrive.app.anki.PronunciationDictionary
import com.ankidrive.app.anki.math.EquationLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EquationTest {

    private fun speak(latex: String, fixes: String = "") =
        MedicalTextCleaner.cleanForSpeech("\\($latex\\)", PronunciationDictionary.parse(fixes))

    private fun show(latex: String) = MedicalTextCleaner.cleanForDisplay("\\($latex\\)")

    private fun check(latex: String, spoken: String, shown: String) {
        assertTrue(latex, MedicalTextCleaner.canReadMath("\\($latex\\)"))
        assertEquals(spoken, speak(latex))
        assertEquals(shown, show(latex))
    }

    @Test
    fun `gas terms sound the same as in normal card text`() {
        check("""\frac{P_aCO_2}{R}""", "P A C O 2 over R", "PaCO2 / R")
        for (latex in listOf("P_aCO_2", "P_{a}CO_{2}", "P_{aCO_2}", "P_{a_{CO_2}}", "PaCO_2", "\\mathrm{P_aCO_2}", "P_a\\text{CO}_2")) {
            assertEquals(latex, "P A C O 2", speak(latex))
        }
        check(
            """P_AO_2 = F_iO_2(P_B - P_{H_2O}) - \frac{P_aCO_2}{R}""",
            "alveolar P O 2 equals F I O 2 times open bracket P B minus P H2O close bracket minus P A C O 2 over R",
            "PAO2 = FiO2(PB − PH2O) − PaCO2 / R"
        )
    }

    @Test
    fun `user pronunciations apply in equations`() {
        assertEquals("P little a C O 2 over R", speak("""\frac{P_aCO_2}{R}""", "PaCO2 = P little a C O 2"))
        assertEquals("mixed venous content", speak("""C_{\text{v}}O_2""", "CvO2 = mixed venous content"))
    }

    @Test
    fun `physiology and pharmacology equations`() {
        check(
            """\dot{V}_{O_2} = CO \times (C_aO_2 - C_vO_2)""",
            "V dot O2 equals C O times open bracket C A O 2 minus C V O 2 close bracket",
            "V\u0307O2 = CO × (CaO2 − CvO2)"
        )
        check(
            """Q = \frac{\pi r^4 \Delta P}{8 \eta l}""",
            "Q equals pi r to the power of 4 delta P over 8 eta l",
            "Q = πr⁴ΔP / (8ηl)"
        )
        check(
            """pH = pK_a + \log_{10}\frac{[HCO_3^-]}{0.03 \times P_{aCO_2}}""",
            "pH equals p K A plus log base 10 of bicarbonate over 0.03 times P A C O 2",
            "pH = pKa + log10 [HCO3⁻] / (0.03 × PaCO2)"
        )
        check("""C(t) = C_0 e^{-kt}""", "C of t equals C 0 e to the power of minus k t", "C(t) = C0e^(−kt)")
        check("""t_{1/2} = \frac{0.693 \times V_d}{CL}""", "t half equals 0.693 times V D over C L", "t½ = 0.693 × Vd / CL")
    }

    @Test
    fun `long fractions say where they start and end`() {
        assertEquals(
            "P V R equals the fraction, M P A P minus P C W P, all over, C O, end of fraction, times 80",
            speak("""PVR = \frac{MPAP - PCWP}{CO} \times 80""")
        )
        assertEquals("A over, B plus C, end of fraction, minus D", speak("""\frac{A}{B + C} - D"""))
    }

    @Test
    fun `chemical equations`() {
        check(
            """\ce{CO2 + H2O <=> H2CO3 <=> H+ + HCO3-}""",
            "CO2 plus H2O equilibrium with H2CO3 equilibrium with H plus, plus bicarbonate",
            "CO2 + H2O ⇌ H2CO3 ⇌ H⁺ + HCO3⁻"
        )
        check("""\ce{Ca^2+ + 2Cl- -> CaCl2}""", "calcium plus 2 chloride leads to Ca Cl 2", "Ca²⁺ + 2Cl⁻ → CaCl2")
    }

    @Test
    fun `units are units and variables are variables`() {
        assertEquals("V equals 8 L", speak("V = 8 L"))
        assertEquals("70 kilograms", speak("""70\,\mathrm{kg}"""))
        assertEquals("65 millimetres of mercury", speak("""65 \text{ mmHg}"""))
        assertEquals("40 millimetres of mercury", speak("40 mmHg"))
        assertEquals("5 micrograms per kilogram per minute", speak("""5\,\mu g/kg/min"""))
        assertEquals("1200 dyne seconds per centimetre to the power of 5", speak("""1200\ \mathrm{dyn \cdot s \cdot cm^{-5}}"""))
        assertEquals("37 degrees Celsius", speak("""37^\circ C"""))
    }

    @Test
    fun `powers`() {
        assertEquals("1.5 times 10 to the power of minus 5", speak("""1.5 \times 10^{-5}"""))
        assertEquals("4 times 10 to the power of 9 per litre", speak("""4 \times 10^9/L"""))
        assertEquals("2 to the power of 5", speak("2^5"))
        assertEquals("x squared plus y cubed", speak("x^2 + y^3"))
        assertEquals("1.5 × 10⁻⁵", show("""1.5 \times 10^{-5}"""))
    }

    @Test
    fun `equations in card text`() {
        val card = """Alveolar gas:<br>\[P_{50} = 26.6\]<br>Next &amp; <b>last</b> [${'$'}]a &lt; b[/${'$'}]"""
        assertEquals("Alveolar gas: P 50 equals 26.6. Next and last A is less than b", MedicalTextCleaner.cleanForSpeech(card))
        val display = MedicalTextCleaner.displayText(card)
        assertEquals(listOf("P50 = 26.6", "a < b"), display.equations.map { display.text.substring(it.start, it.end) })
        assertEquals(listOf("P_{50} = 26.6", "a < b"), display.equations.map { it.equation.latex })
        assertEquals(listOf(true, false), display.equations.map { it.equation.isDisplay })
    }

    @Test
    fun `gap of a cloze card`() {
        assertEquals("P V equals blank", speak("PV = [...]"))
    }

    @Test
    fun `equations that cannot be read are refused, not guessed`() {
        for (latex in listOf("""\begin{pmatrix}1&2\end{pmatrix}""", """\unknown{x}""", """\frac{a}""", "{a", """\left( a""")) {
            assertFalse(latex, MedicalTextCleaner.canReadMath("\\($latex\\)"))
        }
        assertFalse(MedicalTextCleaner.canReadMath("""An equation without its end \(a + b"""))
        assertTrue(MedicalTextCleaner.canReadMath("No equation"))
    }

    @Test
    fun `no input makes the parser crash`() {
        val pieces = listOf("\\", "{", "}", "^", "_", "(", "]", "\\frac", "\\ce{", "\\left", "\\right", "a", "2", "'", "\\begin{aligned}", "&", "|", "-", " ")
        val random = java.util.Random(1)
        repeat(20_000) {
            val latex = (0..random.nextInt(9)).joinToString("") { pieces[random.nextInt(pieces.size)] }
            MedicalTextCleaner.canReadMath("\\($latex\\)")
            MedicalTextCleaner.cleanForDisplay("\\($latex\\)")
        }
    }

    @Test
    fun `long equations break outside brackets`() {
        val latex = """P_AO_2 = F_iO_2(P_B - P_{H_2O}) - \frac{P_aCO_2}{R}"""
        assertEquals(listOf(latex), EquationLines.split(latex, 1))
        assertEquals(listOf("P_AO_2 ", "= F_iO_2(P_B - P_{H_2O}) ", "- \\frac{P_aCO_2}{R}"), EquationLines.split(latex, 3))
        assertEquals(latex, EquationLines.split(latex, 2).joinToString(""))
        assertEquals(listOf("e^{-k}"), EquationLines.split("e^{-k}", 3))
        assertEquals(listOf("\\ce{CO2 + H2O }", "\\ce{<=> H2CO3}"), EquationLines.split("\\ce{CO2 + H2O <=> H2CO3}", 2))
        assertEquals(listOf("x ", "= -5"), EquationLines.split("x = -5", 3))
    }

    // The equations below are from the ANZCA primary deck.

    @Test
    fun `words in equations are read, not spelled`() {
        assertEquals("Osm calc equals 2 times sodium plus glucose plus urea", speak("""Osm_{calc} = 2[Na^{+}] + [glucose] + [urea]"""))
        assertEquals("D equals solubility over the square root of molecular weight", speak("""D= \frac{solubility}{\sqrt{molecular \  weight}}"""))
        assertEquals("A T O T equals albumin plus phosphate", speak("""A_{TOT} = [albumin] + [PO_{4}^{3-}]"""))
        assertEquals("v end diastolic", speak("""v_{end\text{-}diastolic}"""))
        assertEquals("A A gradient equals alveolar P O 2 minus P A O 2", speak("""A\text{-}a\ gradient = P_{A}O_{2} - P_{a}O_{2}"""))
    }

    @Test
    fun `volume of distribution written with over is a fraction`() {
        val card = """\(V_d = { Q \over C_p}\)"""
        assertTrue(MedicalTextCleaner.canReadMath(card))
        assertEquals("V D equals Q over C P", speak("""V_d = { Q \over C_p}"""))
        assertEquals("Vd = Q / Cp", show("""V_d = { Q \over C_p}"""))
    }
}
