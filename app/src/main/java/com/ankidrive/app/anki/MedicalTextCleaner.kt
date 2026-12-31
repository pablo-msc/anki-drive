package com.ankidrive.app.anki

import com.ankidrive.app.anki.math.Equation
import com.ankidrive.app.anki.math.EquationSpeech
import com.ankidrive.app.anki.math.MathMarkup

/** Card text for the screen, with the places in [text] where an equation can be drawn. */
data class DisplayText(val text: String, val equations: List<Placed> = emptyList()) {
    /** [equation] is written on one line in [text] from [start] until [end]. */
    data class Placed(val start: Int, val end: Int, val equation: Equation)
}

object MedicalTextCleaner {

    private val IMG_REGEX = Regex("""<img\b""", RegexOption.IGNORE_CASE)
    private val PICTURE_REGEX = Regex(
        """<img\b[^>]*>(?:(?:\s|<br\s*/?>)*<span\b[^>]*font-size[^>]*>.*?</span>)?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /** Private-use characters that SpeechPlaceholders and PhoneticMarkup do not use. */
    private const val FIRST_EQUATION = '\uE020'
    private const val MAX_EQUATIONS = 0xC0

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("""\s+([.,;:])""")
    private val PUNCT_NEEDS_SPACE_REGEX = Regex("""([.,;:])(?=[^\s\d])""")
    private val REPEATED_PUNCT_REGEX = Regex("""([.,])(?:\s*[.,])+""")
    private val PAUSE_AFTER_PUNCT_REGEX = Regex("""([:;,?!])\s*\.(?=\s|$)""")
    private val LEADING_PUNCT_REGEX = Regex("""^[\s.,]+(?=\s)""")
    private val DISPLAY_SPACES_REGEX = Regex("""[ \t]+""")
    private val DISPLAY_BLANK_LINES_REGEX = Regex("""\n{3,}""")

    private val STYLE_REGEX = Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SCRIPT_REGEX = Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val COMMENT_REGEX = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val SOUND_TAG_REGEX = Regex("""\[sound:[^\]]*\]""", RegexOption.IGNORE_CASE)
    private val TTS_TAG_REGEX = Regex("""\{\{tts[^}]*\}\}""", RegexOption.IGNORE_CASE)

    private val BLOCK_BREAK_REGEX = Regex("""<br\s*/?>|</div>|</p>|</li>|</tr>|<hr\b[^>]*>""", RegexOption.IGNORE_CASE)
    /** A list below a heading: without a pause, the heading runs into the first item. */
    private val LIST_START_REGEX = Regex("""<[uo]l\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val CELL_BREAK_REGEX = Regex("""</t[dh]>\s*(?=<t[dh]\b)""", RegexOption.IGNORE_CASE)
    private val SUB_SUP_TAG_REGEX = Regex("""</?(?:sub|sup)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ANY_TAG_REGEX = Regex("""<[^>]+>""")
    private val NUMERIC_ENTITY_DEC = Regex("""&#(\d+);""")
    private val NUMERIC_ENTITY_HEX = Regex("""&#x([0-9a-fA-F]+);""")

    private val SUB_UNICODE = mapOf(
        '₀' to "0", '₁' to "1", '₂' to "2", '₃' to "3", '₄' to "4",
        '₅' to "5", '₆' to "6", '₇' to "7", '₈' to "8", '₉' to "9"
    )

    private val SUP_UNICODE = mapOf(
        '⁰' to "0", '¹' to "1", '²' to "2", '³' to "3", '⁴' to "4",
        '⁵' to "5", '⁶' to "6", '⁷' to "7", '⁸' to "8", '⁹' to "9",
        '⁺' to "+", '⁻' to "-"
    )

    fun hasImage(rawHtml: String): Boolean = IMG_REGEX.containsMatchIn(rawHtml)

    /** Removes each picture and the caption in small letters below it: neither is of use without the picture. */
    fun withoutPictures(rawHtml: String): String = PICTURE_REGEX.replace(rawHtml, "")

    /** Says that there was a picture, where [withoutPictures] says nothing. */
    fun withPicturesNamed(rawHtml: String): String = PICTURE_REGEX.replace(rawHtml, "<br>Veja a imagem no celular.<br>")

    fun hasMath(rawHtml: String): Boolean = MathMarkup.hasMath(rawHtml)

    /** False if the card has an equation that cannot be read aloud with confidence. */
    fun canReadMath(rawHtml: String): Boolean = MathMarkup.canRead(rawHtml, ::decodeForMath)

    private fun decodeForMath(text: String): String = decodeEntities(text, forSpeech = false)

    fun cleanForSpeech(
        rawHtml: String,
        pronunciations: PronunciationDictionary = PronunciationDictionary.EMPTY,
        lexicon: BundledLexicon = BundledLexicon.EMPTY,
        lexiconMode: BundledLexicon.Mode = BundledLexicon.Mode.OFF
    ): String {
        val hasUserFix = { plain: String ->
            pronunciations.apply(plain, SpeechPlaceholders()).none { it.isLetterOrDigit() }
        }
        var text = stripNonContent(rawHtml)
        // Equations become words first; the rules below then apply to terms such as PaCO2 in them.
        text = MathMarkup.replace(text, ::decodeForMath) { eq ->
            val spoken = eq.speech(hasUserFix) ?: "equação"
            if (eq.isDisplay) "<br>$spoken<br>" else " $spoken "
        }
        text = LIST_START_REGEX.replace(text, "<br>")
        text = CELL_BREAK_REGEX.replace(text, ", ")
        text = BLOCK_BREAK_REGEX.replace(text, ". ")
        text = PowerNotation.convertTags(text) { decodeEntities(it, forSpeech = false) }
        text = SUB_SUP_TAG_REGEX.replace(text, "")
        text = ANY_TAG_REGEX.replace(text, " ")
        text = decodeEntities(text, forSpeech = true)
        text = PowerNotation.convertCarets(replaceUnicodeSub(text))
        // The user's own fixes come first so they override every built-in rule, and are held
        // back as placeholders so later rules can't change them.
        val held = SpeechPlaceholders()
        text = pronunciations.apply(text, held)
        // Then the bundled medical lexicon (words the user already fixed are placeholders now).
        text = lexicon.apply(text, lexiconMode, held)
        text = PortugueseSpeech.expand(text)
        text = replaceUnicodeSup(text)

        text = WHITESPACE_REGEX.replace(text, " ")
        // Remove space before punctuation, then ensure a space after it, but never split
        // decimals or thousands separators ("2.5 mg", "1,000") or ratios ("1:2").
        text = SPACE_BEFORE_PUNCT_REGEX.replace(text, "$1")
        text = PUNCT_NEEDS_SPACE_REGEX.replace(text, "$1 ")
        text = REPEATED_PUNCT_REGEX.replace(text, "$1 ")
        // Held words go back last: punctuation rules must not touch the dots inside IPA.
        text = held.restore(text).replace(EquationSpeech.GUARD, "")
        // An equation on its own line, or a list, gives a pause that can be next to other punctuation.
        text = LEADING_PUNCT_REGEX.replace(PAUSE_AFTER_PUNCT_REGEX.replace(text, "$1"), "")
        text = WHITESPACE_REGEX.replace(text, " ").trim()
        return text
    }

    fun cleanForDisplay(rawHtml: String): String = displayText(rawHtml).text

    fun displayText(rawHtml: String): DisplayText {
        // Each equation is one private-use character until the text around it is clean.
        val equations = mutableListOf<Equation>()
        val html = MathMarkup.replace(stripNonContent(rawHtml), ::decodeForMath) { eq ->
            if (equations.size >= MAX_EQUATIONS) return@replace eq.text()
            equations += eq
            val mark = (FIRST_EQUATION + equations.lastIndex).toString()
            if (eq.isDisplay) "<br>$mark<br>" else mark
        }
        val clean = cleanDisplayHtml(html)
        if (equations.isEmpty()) return DisplayText(clean)

        val out = StringBuilder()
        val placed = mutableListOf<DisplayText.Placed>()
        for (c in clean) {
            val equation = equations.getOrNull(c - FIRST_EQUATION)
            if (equation == null) {
                out.append(c)
            } else {
                val start = out.length
                out.append(equation.text())
                placed += DisplayText.Placed(start, out.length, equation)
            }
        }
        return DisplayText(out.toString(), placed)
    }

    private fun cleanDisplayHtml(html: String): String {
        var text = html
        text = CELL_BREAK_REGEX.replace(text, " | ")
        text = BLOCK_BREAK_REGEX.replace(text, "\n")
        text = PowerNotation.convertTags(text) { decodeEntities(it, forSpeech = false) }
        text = SUB_SUP_TAG_REGEX.replace(text, "")
        text = ANY_TAG_REGEX.replace(text, "")
        text = decodeEntities(text, forSpeech = false)
        // Superscripts stay: 10⁹ without them is a different number.
        text = PowerNotation.convertCarets(replaceUnicodeSub(text))

        return text.lines()
            .map { it.replace(DISPLAY_SPACES_REGEX, " ").trim() }
            .filterIndexed { index, line ->
                line.isNotEmpty() || index > 0
            }
            .joinToString("\n")
            .replace(DISPLAY_BLANK_LINES_REGEX, "\n\n")
            .trim()
    }

    private fun stripNonContent(rawHtml: String): String {
        var text = STYLE_REGEX.replace(rawHtml, "")
        text = SCRIPT_REGEX.replace(text, "")
        text = COMMENT_REGEX.replace(text, "")
        text = SOUND_TAG_REGEX.replace(text, "")
        text = TTS_TAG_REGEX.replace(text, "")
        return text
    }

    private fun decodeEntities(input: String, forSpeech: Boolean): String {
        var text = input
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("\u00A0", " ")
            .replace("&amp;", if (forSpeech) " e " else "&", ignoreCase = true)
            .replace("&lt;", if (forSpeech) " menor que " else "<", ignoreCase = true)
            .replace("&gt;", if (forSpeech) " maior que " else ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&ndash;", "–", ignoreCase = true)
            .replace("&mdash;", "—", ignoreCase = true)
            .replace("&minus;", "−", ignoreCase = true)

        text = NUMERIC_ENTITY_DEC.replace(text) { m ->
            codePointToString(m.groupValues[1].toIntOrNull()) ?: m.value
        }
        text = NUMERIC_ENTITY_HEX.replace(text) { m ->
            codePointToString(m.groupValues[1].toIntOrNull(16)) ?: m.value
        }
        return text
    }

    /** Converts a code point to a string; Int.toChar() would truncate anything above U+FFFF. */
    private fun codePointToString(code: Int?): String? {
        if (code == null || code !in 1..0x10FFFF || code in 0xD800..0xDFFF) return null
        return try {
            String(Character.toChars(code))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun replaceUnicodeSub(input: String): String = replaceChars(input, SUB_UNICODE)

    private fun replaceUnicodeSup(input: String): String = replaceChars(input, SUP_UNICODE)

    private fun replaceChars(input: String, replacements: Map<Char, String>): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val rep = replacements[ch]
            if (rep != null) sb.append(rep) else sb.append(ch)
        }
        return sb.toString()
    }
}
