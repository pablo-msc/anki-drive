package com.ankidrive.app.anki.math

import com.ankidrive.app.anki.PowerNotation

/** Thrown for LaTeX that this app cannot read aloud with confidence. The card is then skipped. */
class UnsupportedLatexException(message: String) : Exception(message)

/** A small syntax tree: only what is necessary to say an equation or write it on one line. */
internal sealed class Node {
    data class Row(val items: List<Node>) : Node()
    /** A variable: one letter, or a Greek letter ("eta" / "η"). */
    data class Letter(val spoken: String, val shown: String) : Node()
    data class Number(val text: String) : Node()
    /** Upright text: a word, a unit or an abbreviation. */
    data class Text(val text: String) : Node()
    /** A chemical species as plain text with its charge, e.g. "HCO3" and "-". */
    data class Chem(val formula: String, val charge: String) : Node()
    /** An operator or relation. [ends] is true if a fraction before it needs no spoken end. */
    data class Op(val spoken: String, val shown: String, val ends: Boolean = true) : Node()
    /** A named function: "natural log of" / "ln". */
    data class Func(val spoken: String, val shown: String) : Node()
    data class Frac(val top: Node, val bottom: Node) : Node()
    data class Root(val index: Node?, val body: Node) : Node()
    data class Script(val base: Node, val sub: Node?, val sup: Node?) : Node()
    data class Accent(val spoken: String, val mark: String, val body: Node) : Node()
    data class Group(val open: String, val body: Row, val close: String) : Node()
    /** A bracket without a partner; the parser pairs the others into [Group]. */
    data class Bracket(val text: String, val opens: Boolean) : Node()
    object Break : Node()
    object Space : Node()
}

internal class LatexParser(private val src: String) {

    private var pos = 0
    private var depth = 0

    fun parse(): Node.Row {
        val row = parseRow { false }
        if (pos < src.length) fail("unexpected '${src[pos]}'")
        return row
    }

    private fun fail(why: String): Nothing = throw UnsupportedLatexException(why)

    private fun parseRow(atEnd: () -> Boolean): Node.Row {
        if (++depth > MAX_DEPTH) fail("nested too deeply")
        val items = mutableListOf<Node>()
        while (pos < src.length && !atEnd()) {
            val c = src[pos]
            when {
                c == '}' -> break
                // "{a \over b}" is the old way to write \frac{a}{b}: all that is before it is the top.
                isCommandHere("over") -> {
                    pos += "\\over".length
                    if (items.isEmpty()) fail("\\over without a top")
                    val bottom = parseRow(atEnd)
                    if (bottom.items.isEmpty()) fail("\\over without a bottom")
                    depth--
                    return Node.Row(listOf(Node.Frac(Node.Row(pairBrackets(items)), bottom)))
                }
                c == '^' || c == '_' || c == '\'' -> items += script(if (items.isEmpty()) Node.Row(emptyList()) else items.removeAt(items.lastIndex))
                else -> parseItem()?.let { items += it }
            }
        }
        depth--
        return Node.Row(pairBrackets(items))
    }

    private fun parseItem(): Node? {
        val c = src[pos]
        if (c.isWhitespace() || c == '~') { pos++; return null }
        if (c == '&') { pos++; return null }
        if (c == '{') return parseGroup()
        if (c == '\\') return parseCommand()
        if (c.isDigit() || (c == '.' && src.getOrNull(pos + 1)?.isDigit() == true)) return Node.Number(readNumber())
        pos++
        return when {
            c in 'a'..'z' || c in 'A'..'Z' -> Node.Letter(c.toString(), c.toString())
            c == '(' || c == '[' -> Node.Bracket(c.toString(), opens = true)
            c == ')' || c == ']' -> Node.Bracket(c.toString(), opens = false)
            else -> CHARS[c] ?: GREEK_CHARS[c]
                ?: if (c.isLetter()) Node.Letter(c.toString(), c.toString()) else fail("character '$c'")
        }
    }

    private fun readNumber(): String {
        val start = pos
        while (pos < src.length) {
            val c = src[pos]
            // "1,000" is one number, "f(1,2)" is two. "1{,}000" is also written for the first.
            val isThousands = c == ',' && THOUSANDS.matchesAt(src, pos)
            if (src.startsWith("{,}", pos)) { pos += 3; continue }
            if (!c.isDigit() && !(c == '.' && src.getOrNull(pos + 1)?.isDigit() == true) && !isThousands) break
            pos++
        }
        return src.substring(start, pos).replace("{,}", ",")
    }

    private fun script(base: Node): Node {
        var sub = (base as? Node.Script)?.sub
        var sup = (base as? Node.Script)?.sup
        val inner = (base as? Node.Script)?.base ?: base
        when (src[pos]) {
            '\'' -> {
                pos++
                sup = sup ?: Node.Row(listOf(Node.Op("prime", "′")))
            }
            '_' -> {
                pos++
                if (sub != null) return Node.Script(base, parseArgument(), null)
                sub = parseArgument()
            }
            else -> {
                pos++
                if (sup != null) return Node.Script(base, null, parseArgument())
                sup = parseArgument()
            }
        }
        return Node.Script(inner, sub, sup)
    }

    private fun parseGroup(): Node.Row {
        pos++ // {
        val row = parseRow { src[pos] == '}' }
        if (src.getOrNull(pos) != '}') fail("missing }")
        pos++
        return row
    }

    /** The argument of a command or a script: a {group}, a command, or one character. */
    private fun parseArgument(): Node {
        skipSpaces()
        if (pos >= src.length) fail("missing argument")
        val c = src[pos]
        if (c == '{') return parseGroup()
        if (c.isDigit()) { pos++; return Node.Number(c.toString()) }
        return parseItem() ?: Node.Row(emptyList())
    }

    private fun skipSpaces() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    /** The unparsed text of a {group}. */
    private fun rawGroup(): String {
        skipSpaces()
        if (src.getOrNull(pos) != '{') {
            if (pos >= src.length) fail("missing argument")
            return src[pos++].toString()
        }
        val start = ++pos
        var open = 1
        while (pos < src.length) {
            when (src[pos]) {
                '\\' -> pos++
                '{' -> open++
                '}' -> if (--open == 0) return src.substring(start, pos++)
            }
            pos++
        }
        fail("missing }")
    }

    private fun optionalArgument(): String? {
        skipSpaces()
        if (src.getOrNull(pos) != '[') return null
        val end = src.indexOf(']', pos)
        if (end < 0) fail("missing ]")
        return src.substring(pos + 1, end).also { pos = end + 1 }
    }

    private fun parseCommand(): Node? {
        pos++ // backslash
        if (pos >= src.length) fail("ends with a backslash")
        if (!isAsciiLetter(src[pos])) {
            return when (val c = src[pos++]) {
                '\\' -> { optionalLineGap(); Node.Break }
                ',', ';', ':', '!', ' ', '>', '\n' -> Node.Space
                '%' -> Node.Text("%")
                '{' -> Node.Bracket("{", opens = true)
                '}' -> Node.Bracket("}", opens = false)
                '$', '#', '&', '_' -> Node.Text(c.toString())
                '|' -> fail("\\|")
                else -> fail("\\$c")
            }
        }
        val start = pos
        while (pos < src.length && isAsciiLetter(src[pos])) pos++
        val name = src.substring(start, pos)
        SYMBOLS[name]?.let { return it }
        return when (name) {
            "frac", "dfrac", "tfrac", "cfrac" -> Node.Frac(parseArgument(), parseArgument())
            "sqrt" -> {
                val index = optionalArgument()?.let { LatexParser(it).parse() }
                Node.Root(index, parseArgument())
            }
            "text", "textrm", "textbf", "textit", "textsf", "texttt", "textnormal", "mbox", "hbox" ->
                plainText(rawGroup())
            "mathrm", "mathbf", "mathit", "mathsf", "mathtt", "mathcal", "boldsymbol", "bm", "rm", "bf", "operatorname" ->
                if (name == "rm" || name == "bf") null else upright(parseArgument())
            "ce" -> ChemParser(rawGroup()).parse()
            "dot" -> Node.Accent("dot", "\u0307", parseArgument())
            "ddot" -> Node.Accent("double dot", "\u0308", parseArgument())
            "bar", "overline" -> Node.Accent("bar", "\u0304", parseArgument())
            "hat", "widehat" -> Node.Accent("hat", "\u0302", parseArgument())
            "tilde", "widetilde" -> Node.Accent("tilde", "\u0303", parseArgument())
            "vec" -> Node.Accent("vector", "\u20D7", parseArgument())
            "boxed", "underline", "mathstrut" -> parseArgument()
            "color" -> { rawGroup(); null }
            "textcolor", "colorbox" -> { rawGroup(); parseArgument() }
            "left" -> parseLeftRight()
            "right" -> fail("\\right without \\left")
            "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr", "biggl", "biggr", "Biggl", "Biggr",
            "displaystyle", "textstyle", "scriptstyle", "limits", "nolimits", "nonumber" -> null
            "begin" -> parseEnvironment()
            else -> fail("\\$name")
        }
    }

    private fun optionalLineGap() {
        if (LINE_GAP.matchesAt(src, pos)) optionalArgument()
    }

    /** \mathrm{mmHg} is one word, but \mathrm{P_aCO_2} is a normal expression. */
    private fun upright(node: Node): Node {
        val items = (node as? Node.Row)?.items ?: listOf(node)
        val out = mutableListOf<Node>()
        val word = StringBuilder()
        fun flush() {
            if (word.isNotEmpty()) out += Node.Text(word.toString())
            word.clear()
        }
        for (item in items) {
            val letter = asciiLetter(item)
            val base = (item as? Node.Script)?.takeIf { it.sub == null }?.let { asciiLetter(it.base) }
            when {
                letter != null -> word.append(letter)
                // "cm^{-5}": the power belongs to the whole unit.
                base != null && PowerNotation.isUnit(word.toString() + base) -> {
                    out += Node.Script(Node.Text(word.toString() + base), null, (item as Node.Script).sup)
                    word.clear()
                }
                else -> { flush(); out += item }
            }
        }
        flush()
        return out.singleOrNull() ?: Node.Row(out)
    }

    private fun asciiLetter(node: Node): String? =
        (node as? Node.Letter)?.shown?.takeIf { it.length == 1 && isAsciiLetter(it[0]) }

    private fun plainText(raw: String): Node {
        val text = raw.replace("\\ ", " ").replace("\\,", " ").replace("\\%", "%").replace("\\&", "&").replace('~', ' ')
        if (text.any { it == '\\' || it == '$' || it == '{' }) fail("commands inside \\text")
        return Node.Text(text)
    }

    private fun parseLeftRight(): Node {
        val open = readDelimiter()
        val row = parseRow { isCommandHere("right") }
        if (!isCommandHere("right")) fail("missing \\right")
        pos += "\\right".length
        return Node.Group(open, row, readDelimiter())
    }

    private fun isCommandHere(name: String): Boolean =
        src.startsWith("\\$name", pos) && src.getOrNull(pos + name.length + 1)?.let { isAsciiLetter(it) } != true

    private fun readDelimiter(): String {
        skipSpaces()
        val c = src.getOrNull(pos) ?: fail("missing delimiter")
        if (c == '\\') {
            for ((name, text) in listOf("\\{" to "{", "\\}" to "}", "\\lbrack" to "[", "\\rbrack" to "]", "\\vert" to "|", "\\lvert" to "|", "\\rvert" to "|")) {
                if (src.startsWith(name, pos)) { pos += name.length; return text }
            }
            fail("delimiter")
        }
        pos++
        return when (c) {
            '.' -> ""
            '(', ')', '[', ']', '|' -> c.toString()
            else -> fail("delimiter '$c'")
        }
    }

    private fun parseEnvironment(): Node {
        val name = rawGroup()
        if (name.removeSuffix("*") !in LINE_ENVIRONMENTS) fail("environment $name")
        if (name == "alignedat" || name == "alignat") rawGroup()
        val row = parseRow { isCommandHere("end") }
        if (!isCommandHere("end")) fail("missing \\end")
        pos += "\\end".length
        rawGroup()
        return row
    }

    /** Turns "( ... )" into a [Node.Group], so that the speech can treat it as one factor. */
    private fun pairBrackets(items: List<Node>): List<Node> {
        val stack = ArrayDeque<Pair<Node.Bracket, MutableList<Node>>>()
        var current = mutableListOf<Node>()
        for (node in items) {
            // A power belongs to the closing bracket when it is parsed: "(a+b)^2".
            val closing = (node as? Node.Bracket) ?: ((node as? Node.Script)?.base as? Node.Bracket)
            when {
                node is Node.Bracket && node.opens -> {
                    stack.addLast(node to current)
                    current = mutableListOf()
                }
                closing != null && !closing.opens && stack.isNotEmpty() -> {
                    val (open, outer) = stack.removeLast()
                    val group = Node.Group(open.text, Node.Row(current), closing.text)
                    outer += if (node is Node.Script) Node.Script(group, node.sub, node.sup) else group
                    current = outer
                }
                closing != null -> fail("bracket without a partner")
                else -> current += node
            }
        }
        if (stack.isNotEmpty()) fail("bracket without a partner")
        return current
    }

    internal companion object {
        private const val MAX_DEPTH = 60
        private val THOUSANDS = Regex(""",\d{3}(?!\d)""")
        private val LINE_GAP = Regex("""\s*\[\s*-?[\d.]+\s*(?:pt|em|ex|mm|cm)\s*]""")
        private val LINE_ENVIRONMENTS = setOf(
            "aligned", "align", "alignedat", "alignat", "gather", "gathered", "split", "equation", "displaymath", "math", "eqnarray"
        )

        fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

        private fun op(spoken: String, shown: String, ends: Boolean = true) = Node.Op(spoken, shown, ends)

        private val CHARS: Map<Char, Node> = mapOf(
            '=' to op("equals", "="), '+' to op("plus", "+"),
            '-' to op("minus", "−"), '−' to op("minus", "−"), '–' to op("minus", "−"),
            '*' to op("times", "×", ends = false), '×' to op("times", "×", ends = false),
            '·' to op("times", "·", ends = false), '⋅' to op("times", "·", ends = false),
            '÷' to op("divided by", "÷", ends = false), '/' to op("over", "/", ends = false),
            '<' to op("is less than", "<"), '>' to op("is greater than", ">"),
            '≤' to op("is less than or equal to", "≤"), '≥' to op("is greater than or equal to", "≥"),
            '≈' to op("is approximately", "≈"), '±' to op("plus or minus", "±"), '≠' to op("is not equal to", "≠"),
            '∝' to op("is proportional to", "∝"),
            '→' to op("leads to", "→"), '⇌' to op("equilibrium with", "⇌"),
            '↑' to op("increased", "↑"), '↓' to op("decreased", "↓"),
            ',' to op(",", ","), ';' to op(",", ";"), '.' to op(".", "."), ':' to op("to", ":"), '!' to op("factorial", "!"),
            '|' to op("given", "|"), '%' to Node.Text("%"), '°' to op("degrees", "°"), '…' to op("and so on", "…"),
            '∞' to Node.Letter("infinity", "∞")
        )

        private val GREEK = listOf(
            "alpha" to 'α', "beta" to 'β', "gamma" to 'γ', "delta" to 'δ', "epsilon" to 'ε', "zeta" to 'ζ', "eta" to 'η',
            "theta" to 'θ', "iota" to 'ι', "kappa" to 'κ', "lambda" to 'λ', "mu" to 'μ', "nu" to 'ν', "xi" to 'ξ', "pi" to 'π',
            "rho" to 'ρ', "sigma" to 'σ', "tau" to 'τ', "phi" to 'φ', "chi" to 'χ', "psi" to 'ψ', "omega" to 'ω',
            "Gamma" to 'Γ', "Delta" to 'Δ', "Theta" to 'Θ', "Lambda" to 'Λ', "Pi" to 'Π', "Sigma" to 'Σ', "Phi" to 'Φ',
            "Psi" to 'Ψ', "Omega" to 'Ω'
        )
        private val GREEK_CHARS: Map<Char, Node> =
            GREEK.associate { (name, c) -> c to Node.Letter(name.lowercase(), c.toString()) } + ('µ' to Node.Letter("mu", "μ"))

        private val SYMBOLS: Map<String, Node> = buildMap {
            for ((name, c) in GREEK) put(name, Node.Letter(name.lowercase(), c.toString()))
            put("varepsilon", Node.Letter("epsilon", "ε"))
            put("varphi", Node.Letter("phi", "φ"))
            put("vartheta", Node.Letter("theta", "θ"))
            put("infty", Node.Letter("infinity", "∞"))
            put("partial", Node.Letter("partial", "∂"))
            put("ell", Node.Letter("l", "l"))
            for ((names, node) in listOf(
                "times" to op("times", "×", ends = false), "cdot" to op("times", "·", ends = false),
                "div" to op("divided by", "÷", ends = false), "pm" to op("plus or minus", "±"),
                "le leq leqslant" to op("is less than or equal to", "≤"), "ge geq geqslant" to op("is greater than or equal to", "≥"),
                "lt" to op("is less than", "<"), "gt" to op("is greater than", ">"),
                "ll" to op("is much less than", "≪"), "gg" to op("is much greater than", "≫"),
                "ne neq" to op("is not equal to", "≠"), "approx sim simeq" to op("is approximately", "≈"),
                "equiv" to op("is equivalent to", "≡"), "propto" to op("is proportional to", "∝"),
                "to rightarrow longrightarrow Rightarrow implies" to op("leads to", "→"),
                "leftarrow" to op("from", "←"),
                "rightleftharpoons leftrightarrow leftrightharpoons Leftrightarrow" to op("equilibrium with", "⇌"),
                "uparrow" to op("increased", "↑"), "downarrow" to op("decreased", "↓"),
                "mid vert" to op("given", "|"), "slash" to op("over", "/", ends = false),
                "ldots dots cdots" to op("and so on", "…"), "therefore" to op("therefore", "∴"),
                "circ degree" to op("degrees", "°"), "prime" to op("prime", "′"),
                "sum" to Node.Func("the sum", "Σ"), "prod" to Node.Func("the product", "∏"), "int" to Node.Func("the integral", "∫"),
                "lim" to Node.Func("the limit", "lim"), "ln" to Node.Func("natural log", "ln"), "log" to Node.Func("log", "log"),
                "exp" to Node.Func("the exponential", "exp"), "sin" to Node.Func("sine", "sin"), "cos" to Node.Func("cosine", "cos"),
                "tan" to Node.Func("tan", "tan"), "min" to Node.Func("the minimum", "min"), "max" to Node.Func("the maximum", "max"),
                "quad qquad thinspace enspace" to Node.Space
            )) for (name in names.split(' ')) put(name, node)
        }
    }
}

/** The common part of mhchem's \ce{...}: species, charges, coefficients and reaction arrows. */
internal class ChemParser(private val src: String) {

    private var pos = 0

    fun parse(): Node.Row {
        val items = mutableListOf<Node>()
        while (pos < src.length) {
            val c = src[pos]
            val arrow = ARROWS.firstOrNull { src.startsWith(it.first, pos) }
            when {
                c.isWhitespace() -> pos++
                arrow != null -> {
                    pos += arrow.first.length
                    items += arrow.second
                    while (src.getOrNull(pos) == '[') items += Node.Row(listOf(Node.Text(", with " + label() + ","))).items
                }
                c == '+' && src.getOrNull(pos + 1)?.isWhitespace() != false -> { pos++; items += Node.Op("plus", "+") }
                STATE.matchesAt(src, pos) -> pos += STATE.matchAt(src, pos)!!.value.length
                c.isDigit() -> {
                    val number = NUMBER.matchAt(src, pos)!!.value
                    pos += number.length
                    items += Node.Number(number)
                }
                c == '[' || c == ']' -> pos++ // Concentration or complex: the species is read alone.
                LatexParser.isAsciiLetter(c) || c == '(' -> items += species()
                else -> throw UnsupportedLatexException("\\ce character '$c'")
            }
        }
        return Node.Row(items)
    }

    private fun label(): String {
        val end = src.indexOf(']', pos)
        if (end < 0) throw UnsupportedLatexException("\\ce arrow label")
        val text = src.substring(pos + 1, end)
        pos = end + 1
        if (!PLAIN_LABEL.matches(text)) throw UnsupportedLatexException("\\ce arrow label")
        return text
    }

    private fun species(): Node.Chem {
        val formula = StringBuilder()
        var charge = ""
        while (pos < src.length) {
            val c = src[pos]
            when {
                STATE.matchesAt(src, pos) -> break
                LatexParser.isAsciiLetter(c) || c.isDigit() || c == '(' || c == ')' -> { formula.append(c); pos++ }
                c == '_' -> { pos++; formula.append(scriptText()) }
                c == '^' -> { pos++; charge = scriptText() }
                (c == '+' || c == '-') && isChargeEnd(pos + 1) -> { charge = c.toString(); pos++ }
                else -> break
            }
        }
        if (!CHARGE.matches(charge)) throw UnsupportedLatexException("\\ce charge '$charge'")
        return Node.Chem(formula.toString(), charge)
    }

    /** "H+ + ..." has a charge; "CO2+H2O" and "C-C" do not. */
    private fun isChargeEnd(i: Int): Boolean = src.getOrNull(i).let { it == null || it.isWhitespace() || it == ']' || it == ')' }

    private fun scriptText(): String {
        if (src.getOrNull(pos) == '{') {
            val end = src.indexOf('}', pos)
            if (end < 0) throw UnsupportedLatexException("\\ce script")
            return src.substring(pos + 1, end).also { pos = end + 1 }
        }
        val m = SHORT_SCRIPT.matchAt(src, pos) ?: throw UnsupportedLatexException("\\ce script")
        pos += m.value.length
        return m.value
    }

    private companion object {
        val ARROWS = listOf(
            "<=>>" to Node.Op("equilibrium with", "⇌"), "<<=>" to Node.Op("equilibrium with", "⇌"),
            "<=>" to Node.Op("equilibrium with", "⇌"), "<->" to Node.Op("equilibrium with", "⇌"),
            "->" to Node.Op("leads to", "→"), "<-" to Node.Op("from", "←")
        )
        val STATE = Regex("""\((?:s|l|g|aq)\)""")
        val NUMBER = Regex("""\d+(?:[./]\d+)?""")
        val PLAIN_LABEL = Regex("""[\p{L}\p{N} \-]+""")
        val SHORT_SCRIPT = Regex("""\d*[+\-]|\d+""")
        val CHARGE = Regex("""(?:\d*[+\-])?""")
    }
}
