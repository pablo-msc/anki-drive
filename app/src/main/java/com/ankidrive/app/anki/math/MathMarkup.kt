package com.ankidrive.app.anki.math

/** One equation of a card. [latex] is plain LaTeX without delimiters, tags or entities. */
data class Equation(val latex: String, val isDisplay: Boolean) {

    private val tree: Node.Row? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        try {
            LatexParser(latex).parse()
        } catch (_: UnsupportedLatexException) {
            null
        }
    }

    /** The equation in words, or null if the app cannot read it with confidence. */
    fun speech(hasUserFix: (String) -> Boolean = { false }): String? = try {
        tree?.let { EquationSpeech(hasUserFix).speak(it) }?.takeIf { s -> s.any { it.isLetterOrDigit() } }
    } catch (_: UnsupportedLatexException) {
        null
    }

    /** The equation on one line of text; the LaTeX itself if it cannot be parsed. */
    fun text(): String = tree?.let { EquationText.write(it) }?.ifBlank { null } ?: latex
}

/** Finds MathJax and the old Anki LaTeX markup in the HTML of a card. */
object MathMarkup {

    private val OPTIONS = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)

    private val EQUATION = Regex(
        """\\\((.*?)\\\)""" +
            """|\\\[(.*?)\\]""" +
            """|\[\$\$](.*?)\[/\$\$]""" +
            """|\[\$](.*?)\[/\$]""" +
            """|\[latex](.*?)\[/latex]""" +
            """|<anki-mathjax\b([^>]*)>(.*?)</anki-mathjax>""" +
            """|\$\$(.+?)\$\$""",
        OPTIONS
    )

    /** A start of an equation. Without its end, the card has an equation that cannot be read. */
    private val START = Regex("""\\\(|\\\[|\[\$\$?]|\$\$|\[latex]|<anki-mathjax\b""", RegexOption.IGNORE_CASE)

    private val TAG = Regex("""</?[a-z][^>]*>""", RegexOption.IGNORE_CASE)
    private val COMMENT = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val LATEX_WRAPPER = Regex("""^(?:\$\$?|\\begin\{(?:displaymath|math)\})(.*?)(?:\$\$?|\\end\{(?:displaymath|math)\})$""", RegexOption.DOT_MATCHES_ALL)

    fun hasMath(html: String): Boolean = START.containsMatchIn(html)

    /** Replaces each equation with the result of [write]. [decode] turns HTML entities into characters. */
    fun replace(html: String, decode: (String) -> String, write: (Equation) -> String): String =
        EQUATION.replace(html) { write(equation(it, decode)) }

    fun equations(html: String, decode: (String) -> String): List<Equation> =
        EQUATION.findAll(html).map { equation(it, decode) }.toList()

    /** False if any equation in the card cannot be read aloud. */
    fun canRead(html: String, decode: (String) -> String): Boolean =
        !hasMath(EQUATION.replace(html, " ")) && equations(html, decode).all { it.speech() != null }

    private fun equation(m: MatchResult, decode: (String) -> String): Equation {
        val g = m.groupValues
        val body = (1..8).filter { it != 6 }.firstNotNullOf { i -> m.groups[i]?.value }
        val isDisplay = m.groups[2] != null || m.groups[3] != null || m.groups[8] != null ||
            g[6].contains(Regex("""block\s*=\s*["']?true""", RegexOption.IGNORE_CASE))
        var latex = TAG.replace(COMMENT.replace(body, ""), " ")
        latex = decode(latex).replace('\u00A0', ' ').trim()
        if (m.groups[5] != null) LATEX_WRAPPER.find(latex)?.let { latex = it.groupValues[1].trim() }
        return Equation(latex, isDisplay)
    }
}
