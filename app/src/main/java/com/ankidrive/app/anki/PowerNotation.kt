package com.ankidrive.app.anki

/**
 * Powers of ten and powers of units ("10⁹/L", "10⁻⁵", "kg/m²", "mL·kg⁻¹·min⁻¹").
 *
 * [convertTags] and [convertCarets] write every numeric superscript as Unicode, and are used
 * for both the display text and the speech text. [speak] then turns the powers into words. Ion
 * charges ("Ca²⁺") and isotopes ("¹³¹I") are not powers, so [speak] leaves them alone.
 */
internal object PowerNotation {

    private const val SUP_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private const val ANY_SUP = SUP_DIGITS + "⁺⁻"
    private const val MINUS_SIGNS = "\\-‐‑‒–−"

    private val SUP_TAG = Regex("""<sup\b[^>]*>(.*?)</sup>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ANY_TAG = Regex("""<[^>]+>""")
    private val DECIMAL_POWER = Regex("""[$MINUS_SIGNS]?\d+\.\d+""")

    /** Formatting tags in front of a superscript ("<b>10</b>⁹") must not separate it from its base. */
    private val INLINE_TAGS_BEFORE_POWER =
        Regex("""(?:</?(?:b|i|u|em|strong|span|font)\b[^>]*>)+(?=[$ANY_SUP^])""", RegexOption.IGNORE_CASE)

    // ---- Units -----------------------------------------------------------------------------

    private data class Name(val singular: String, val plural: String)

    /** The normal speech units, plus some that are only safe to recognise next to a power. */
    private val UNITS: Map<String, Name> = buildMap {
        for ((symbol, unit) in MedicalSpeechExpander.UNITS) {
            if (symbol != "%") put(symbol, Name(unit.singular, unit.plural))
        }
        for ((symbol, name) in listOf(
            "m" to "metre", "km" to "kilometre", "dm" to "decimetre", "l" to "litre", "dl" to "decilitre",
            "mol" to "mole", "dyn" to "dyne", "dyne" to "dyne", "N" to "newton", "Pa" to "pascal",
            "J" to "joule", "W" to "watt", "K" to "kelvin"
        )) put(symbol, Name(name, name + "s"))
        put("°C", Name("degree Celsius", "degrees Celsius"))
        // The micro sign and the Greek letter mu look the same.
        for ((symbol, name) in toMap()) if (symbol.startsWith("µ")) put("μ" + symbol.drop(1), name)
    }

    /** With a positive power and no number or other unit, these can be variables (s² is variance). */
    private val AMBIGUOUS_ALONE = setOf("s", "h", "g", "L", "l", "N", "J", "W", "K")

    private val UNIT = "(?:" + UNITS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")"

    // ---- Patterns --------------------------------------------------------------------------

    private const val NUMBER = """\d+(?:[.,]\d+){0,6}"""

    /** A complete power. "²⁺" is a charge, so a sign after the digits is not accepted. */
    private const val POWER = """(?:[⁺⁻]?[$SUP_DIGITS]+(?![$ANY_SUP])|\^[$MINUS_SIGNS]?\d+\.\d+)"""

    private const val INTEGER = """[$MINUS_SIGNS+]?\d+"""
    private val CARET = Regex(
        """((?<!\d)10|(?<!\p{L})$UNIT)\^(?:\{($INTEGER)\}|\(($INTEGER)\)|($INTEGER)(?!\d|\.\d))"""
    )

    /** "5 x 10⁹": the letter x is a multiplication sign here. */
    private val TIMES_TEN = Regex("""(?<=\d)\s*[xX*·⋅]\s*(?=10[$ANY_SUP^])""")

    /** "10⁹", "10³⁻⁵" (a range of powers), with an optional "/L" or " cells/L" after it. */
    private val TEN = Regex(
        """(?<!\d)10($POWER|[$SUP_DIGITS]+⁻[$SUP_DIGITS]+(?![$ANY_SUP]))""" +
            """(?:(\s\p{L}+)?\s?/\s?($UNIT(?:\s?/\s?$UNIT)*)(?![\p{L}\p{N}$ANY_SUP^·⋅/]))?"""
    )

    private val FACTOR = """$UNIT$POWER?"""
    private val POWERED_FACTOR = """(?:$NUMBER\s?)?$UNIT$POWER"""

    /** Units multiplied or divided, e.g. "90 mL/min/1.73 m²". A space only joins powered units. */
    private val COMPOUND = Regex(
        """(?<![\p{L}\p{N}.,])($NUMBER)?\s?([/·⋅]\s?)?($FACTOR(?:\s?[/·⋅]\s?$POWERED_FACTOR|\s?[/·⋅]\s?$FACTOR|\.$POWERED_FACTOR|\.$FACTOR|\s$POWERED_FACTOR){0,8})(?![\p{L}\p{N}$ANY_SUP^])""" +
            """|(?<=\p{L})()([/·⋅]\s?)($FACTOR(?:\s?[/·⋅]\s?$FACTOR|\.$FACTOR|\s$POWERED_FACTOR){0,8})(?![\p{L}\p{N}$ANY_SUP^])"""
    )
    private val COMPOUND_PART = Regex("""(\s?[/·⋅.]\s?|\s)?($NUMBER)?\s?($UNIT)($POWER)?""")

    private val DECIMAL_POWER_LEFT = Regex("""(?<=[\p{L}\p{N})\]])\^([$MINUS_SIGNS]?\d+\.\d+)""")

    // ---- Shared by display and speech --------------------------------------------------------

    /** "<sup>-5</sup>" → "⁻⁵". Text that is not a number ("1<sup>st</sup>") only loses the tag. */
    fun convertTags(html: String, decode: (String) -> String): String {
        val text = SUP_TAG.replace(html) { m ->
            val inner = decode(ANY_TAG.replace(m.groupValues[1], "")).trim()
            when {
                DECIMAL_POWER.matches(inner) -> "^$inner"
                else -> toSuperscript(inner) ?: m.groupValues[1]
            }
        }
        return INLINE_TAGS_BEFORE_POWER.replace(text, "")
    }

    /** "10^9" → "10⁹", "m^2" → "m²". */
    fun convertCarets(text: String): String = CARET.replace(text) { m ->
        val power = m.groupValues.drop(2).first { it.isNotEmpty() }
        m.groupValues[1] + toSuperscript(power)
    }

    /** "-5" → "⁻⁵"; null if [text] has anything else than digits and signs. */
    fun superscript(text: String): String? = toSuperscript(text)

    fun isUnit(symbol: String): Boolean = symbol in UNITS

    private fun toSuperscript(text: String): String? {
        if (text.isEmpty()) return null
        return buildString {
            for (c in text) {
                append(
                    when (c) {
                        in '0'..'9' -> SUP_DIGITS[c - '0']
                        '+' -> '⁺'
                        '-', '‐', '‑', '‒', '–', '−' -> '⁻'
                        in ANY_SUP -> c
                        else -> return null
                    }
                )
            }
        }
    }

    // ---- Speech ------------------------------------------------------------------------------

    /**
     * Turns powers into words. [hasUserFix] says whether the person has their own pronunciation
     * for a plain form such as "m2"; that one then wins.
     */
    fun speak(input: String, hasUserFix: (String) -> Boolean = { false }): String {
        var text = TIMES_TEN.replace(input, " times ")
        text = TEN.replace(text) { m ->
            val (power, word, units) = m.destructured
            if (hasUserFix("10" + plain(power))) return@replace m.value
            val per = units.split('/').map { it.trim() }.filter { it.isNotEmpty() }
                .joinToString("") { " per " + UNITS.getValue(it).singular }
            val counted = UNITS[word.trim()]?.let { " " + it.plural } ?: word
            "10 to the power of " + spokenNumber(power) + counted + per
        }
        text = COMPOUND.replace(text) { m ->
            val offset = if (m.groups[3] != null) 1 else 4
            speakCompound(
                m.value, m.groupValues[offset], m.groupValues[offset + 1], m.groupValues[offset + 2], hasUserFix
            )
        }
        return DECIMAL_POWER_LEFT.replace(text) { " to the power of " + spokenNumber(it.groupValues[1]) }
    }

    private class Part(val divided: Boolean, val number: String, val unit: String, val power: String)

    private fun speakCompound(
        original: String, number: String, lead: String, units: String, hasUserFix: (String) -> Boolean
    ): String {
        val parts = COMPOUND_PART.findAll(units).mapIndexed { i, m ->
            val separator = if (i == 0) lead else m.groupValues[1]
            val power = plain(m.groupValues[4])
            Part('/' in separator || power.startsWith("-"), m.groupValues[2], m.groupValues[3], power.trimStart('-', '+'))
        }.toList()

        // Units without any power belong to MedicalSpeechExpander.
        if (parts.none { it.power.isNotEmpty() }) return original
        val only = parts.singleOrNull()
        if (only != null && number.isEmpty() && !only.divided && only.unit in AMBIGUOUS_ALONE) return original
        if (COMPOUND_PART.findAll(units).any { it.groupValues[4].isNotEmpty() && hasUserFix(it.groupValues[3] + plain(it.groupValues[4])) }) {
            return original
        }

        // "dyne seconds per ...": only the last unit before the first "per" is plural.
        val lastOnTop = parts.indexOfFirst { it.divided }.let { if (it < 0) parts.size else it } - 1
        val words = parts.mapIndexed { i, part ->
            val name = UNITS.getValue(part.unit)
            val plural = if (part.number.isNotEmpty()) part.number != "1" else i == lastOnTop && number != "1"
            listOf(
                if (part.divided) "per" else "",
                part.number,
                if (plural) name.plural else name.singular,
                when (part.power) {
                    "", "1" -> ""
                    "2" -> "squared"
                    "3" -> "cubed"
                    else -> "to the power of " + part.power
                }
            ).filter { it.isNotEmpty() }.joinToString(" ")
        }
        return "$number " + words.joinToString(" ")
    }

    /** "⁻⁵" → "minus 5", "³⁻⁵" → "3 to 5". */
    private fun spokenNumber(power: String): String {
        val text = plain(power).removePrefix("+")
        return if (text.startsWith("-")) "minus " + text.drop(1) else text.replace("-", " to ")
    }

    private fun plain(power: String): String = buildString {
        for (c in power) {
            when (c) {
                '^' -> Unit
                '⁺' -> append('+')
                '⁻', '-', '‐', '‑', '‒', '–', '−' -> append('-')
                in SUP_DIGITS -> append(SUP_DIGITS.indexOf(c))
                else -> append(c)
            }
        }
    }
}
