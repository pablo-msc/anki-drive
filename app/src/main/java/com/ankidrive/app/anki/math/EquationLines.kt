package com.ankidrive.app.anki.math

/** Breaks a long equation into lines at "=", "+" and similar signs that are outside all brackets. */
object EquationLines {

    private val RELATIONS = setOf("=", "\\approx", "\\propto", "\\rightarrow", "\\to", "\\rightleftharpoons", "\\leq", "\\geq", "\\le", "\\ge")
    private val SIGNS = setOf("+", "-", "\\times", "\\pm")
    private val REACTION = Regex("""\s*\\ce\{([^{}]*)\}\s*""")
    private val ARROW = Regex("""(?<=\s)(?:<=>>|<<=>|<=>|<->|->|<-)(?=\s|\[)""")
    private val TOKEN = Regex("""\\[A-Za-z]+|\\.|.""", RegexOption.DOT_MATCHES_ALL)

    /** At most [maxLines] lines of about equal length; one line if there is no good place to break. */
    fun split(latex: String, maxLines: Int): List<String> {
        if (maxLines <= 1 || latex.contains("\\begin") || latex.contains("\\\\")) return listOf(latex)
        val reaction = REACTION.matchEntire(latex)
        val parts = if (reaction != null) reactionParts(reaction.groupValues[1]) else parts(latex)
        if (parts.size <= 1) return listOf(latex)
        if (parts.size <= maxLines) return parts

        // The shortest line length that needs no more than maxLines.
        for (limit in parts.maxOf { it.length }..latex.length) {
            val lines = mutableListOf<String>()
            for (part in parts) {
                if (lines.isNotEmpty() && lines.last().length + part.length <= limit) lines[lines.lastIndex] += part
                else lines += part
            }
            if (lines.size <= maxLines) return lines
        }
        return listOf(latex)
    }

    /** "\ce{A + B -> C}" → "\ce{A + B }", "\ce{-> C}". */
    private fun reactionParts(chemistry: String): List<String> {
        val starts = listOf(0) + ARROW.findAll(chemistry).map { it.range.first }.filter { it > 0 }
        return starts.mapIndexed { i, start -> "\\ce{" + chemistry.substring(start, starts.getOrElse(i + 1) { chemistry.length }) + "}" }
    }

    /** Each part after the first starts with its own sign: "a = b + c" → "a ", "= b ", "+ c". */
    private fun parts(latex: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        var afterTerm = false
        for (m in TOKEN.findAll(latex)) {
            val token = m.value
            when (token) {
                "{", "(", "[", "\\left" -> depth++
                "}", ")", "]", "\\right" -> depth--
            }
            // "\left(" and "\right)" count twice in each direction, which is still balanced.
            val breaks = depth == 0 && (token in RELATIONS || token in SIGNS && afterTerm)
            if (breaks && current.isNotBlank()) {
                parts += current.toString()
                current.clear()
            }
            current.append(token)
            if (token.isNotBlank()) afterTerm = token !in RELATIONS && token !in SIGNS && token != "^" && token != "_"
        }
        if (current.isNotBlank()) parts += current.toString()
        return if (depth == 0) parts else listOf(latex)
    }
}
