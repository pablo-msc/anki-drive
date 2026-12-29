package com.ankidrive.app.anki.math

import com.ankidrive.app.anki.MedicalSpeechExpander
import com.ankidrive.app.anki.PowerNotation

/**
 * Turns an equation into words. Terms that the app already knows from normal card text (PaCO2,
 * HCO3-, mmHg, 10⁻⁵) are written in their plain form, so that the normal speech rules and the
 * person's own pronunciations apply to them: "\frac{P_aCO_2}{R}" becomes "PaCO2 over R".
 *
 * Variables get an invisible [GUARD] in front, so that "8 L" in an equation is not read as litres.
 */
internal class EquationSpeech(private val hasUserFix: (String) -> Boolean = { false }) {

    fun speak(row: Node.Row): String = tidy(row(row.items))

    private fun tidy(s: String): String =
        s.replace(SPACES, " ").replace(SPACE_BEFORE_COMMA, "$1").replace(COMMAS, ",").replace(COMMA_DOT, ".").trim(' ', ',')

    private fun words(node: Node): String = when (node) {
        is Node.Row -> row(node.items)
        else -> row(listOf(node))
    }

    private fun row(all: List<Node>): String {
        val items = joinWords(all).filter { it !is Node.Space && !(it is Node.Row && it.items.isEmpty()) }.flatMap(::unwrap)
        val out = StringBuilder()
        var i = 0
        var afterFactor = false
        var afterNumber = false
        var afterUnit = false
        var afterTen = false
        while (i < items.size) {
            val node = items[i]
            val next = items.getOrNull(i + 1)

            val unit = if (afterNumber || afterUnit) unitAt(items, i) else null
            if (unit != null) {
                out.append(if (out.endsWith("/") || out.endsWith("·")) "" else " ").append(unit.first)
                i = unit.second
                afterFactor = true; afterNumber = false; afterUnit = true
                continue
            }
            // "mL/kg", "dyn·s" and "10⁹/L" are left for the normal unit rules.
            if (afterUnit && node is Node.Op && node.shown in setOf("/", "·") && unitAt(items, i + 1) != null) {
                out.append(node.shown)
                i++
                continue
            }
            if (afterTen && node is Node.Op && node.shown == "/" && plain(next ?: Node.Break) == "L") {
                out.append("/L ")
                i += 2
                afterTen = false; afterFactor = true
                continue
            }
            val known = knownTermAt(items, i)
            if (known != null) {
                out.append(' ').append(known.first).append(' ')
                i = known.second
                afterFactor = true; afterNumber = false; afterUnit = false
                continue
            }

            when (node) {
                // "H plus, plus bicarbonate"
                is Node.Op -> out.append(if (node.shown == "+" && out.trimEnd().endsWith("H+")) ", " else " ").append(node.spoken).append(' ')
                is Node.Break -> out.append(". ")
                is Node.Func -> out.append(' ').append(function(node, null, null, next))
                is Node.Script ->
                    if (node.base is Node.Func) out.append(' ').append(function(node.base, node.sub, node.sup, next))
                    else {
                        if (afterFactor && node.base is Node.Group) out.append(" times ")
                        out.append(' ').append(script(node, next))
                    }
                is Node.Group -> {
                    val function = items.getOrNull(i - 1).let { it is Node.Func || (it as? Node.Script)?.base is Node.Func }
                    out.append(' ').append(group(node, items.getOrNull(i - 1), afterFactor, function && endsTerm(next)))
                }
                is Node.Frac -> {
                    if (afterFactor) out.append(" times ")
                    out.append(' ').append(fraction(node, afterOther = i > 0, next = next))
                }
                is Node.Root -> {
                    if (afterFactor) out.append(" times ")
                    out.append(' ').append(root(node, next))
                }
                else -> out.append(' ').append(single(node))
            }
            afterTen = node is Node.Script && isTen(node.base)
            if (!afterTen) out.append(' ')
            afterFactor = node !is Node.Op && node !is Node.Break && !isFunction(node)
            afterNumber = node is Node.Number || (node is Node.Script && isTen(node.base))
            afterUnit = node is Node.Text && PowerNotation.isUnit(node.text.trim())
            i++
            // "37^\circ C"
            if (isDegrees(node) && plain(next ?: Node.Break) in TEMPERATURES) {
                out.append(TEMPERATURES[plain(next!!)])
                i++
            }
        }
        return out.toString()
    }

    /** {{x}} and {x} say the same as x; an ordinary {a+b} must stay together only for scripts. */
    private fun unwrap(node: Node): List<Node> =
        if (node is Node.Row) node.items.filter { it !is Node.Space }.flatMap(::unwrap) else listOf(node)

    private fun isFunction(node: Node) = node is Node.Func || (node as? Node.Script)?.base is Node.Func

    private fun isDegrees(node: Node) =
        (node as? Node.Op)?.shown == "°" || ((node as? Node.Script)?.sup?.let { only(it) } as? Node.Op)?.shown == "°"

    private fun endsTerm(next: Node?) = next == null || next is Node.Break || (next is Node.Op && next.ends)

    private fun only(node: Node): Node? = if (node is Node.Row) unwrap(node).singleOrNull() else node

    // ---- Known terms ---------------------------------------------------------------------------

    /** The longest known term that starts at [start], over whole items: P_a, C, O_2 → "PaCO2". */
    private fun knownTermAt(items: List<Node>, start: Int): Pair<String, Int>? {
        val term = StringBuilder()
        var best: Pair<String, Int>? = null
        for (i in start until items.size) {
            term.append(plain(items[i]) ?: break)
            if (term.length > MAX_TERM) break
            if (term.length < 2) continue
            known(term.toString())?.let { best = it to i + 1 }
        }
        return best
    }

    /** "Dose" and "[glucose]" in plain letters are words, not D times o times s times e. */
    private fun joinWords(items: List<Node>): List<Node> {
        val out = mutableListOf<Node>()
        var i = 0
        while (i < items.size) {
            val letters = items.drop(i).takeWhile { it is Node.Letter }.map { plain(it) ?: " " }
            // In "Dose_{max}" the last letter holds the subscript.
            val last = items.getOrNull(i + letters.size) as? Node.Script
            val lastLetter = (last?.base as? Node.Letter)?.let(::plain) ?: ""
            val run = letters.joinToString("") + lastLetter
            val startsRun = i == 0 || items[i - 1] !is Node.Letter
            val word = WORD.matchAt(run, 0)?.value?.takeIf { w ->
                w.any { it in "aeiou" } && (w[0].isUpperCase() || startsRun && (w.length >= 5 || w in SHORT_WORDS))
            } ?: SHORT_NAMES.matchAt(run, 0)?.value
            if (word == null) {
                out += items[i++]
            } else {
                out += if (word.length > letters.size) Node.Script(Node.Text(word), last!!.sub, last.sup) else Node.Text(word)
                i += word.length
            }
        }
        return out
    }

    private fun known(term: String): String? = when {
        !term.any { it.isLetter() } -> null
        hasUserFix(term) || MedicalSpeechExpander.isKnownTerm(term) -> term
        else -> TERMS[term]
    }

    /** After a number, "m m H g" is a unit, and so is "\mu g". */
    private fun unitAt(items: List<Node>, start: Int): Pair<String, Int>? {
        val first = items.getOrNull(start) ?: return null
        val unit = StringBuilder()
        var best: Pair<String, Int>? = null
        for (i in start until items.size) {
            val node = items[i]
            val base = (node as? Node.Script)?.takeIf { it.sub == null }?.base ?: node
            val part = if (i == start && (base as? Node.Letter)?.shown == "μ") "µ" else plain(base) ?: break
            unit.append(part)
            val isUnit = PowerNotation.isUnit(unit.toString()) && (unit.length > 1 || first is Node.Text)
            if (node is Node.Script && base !== node) {
                val power = node.sup?.let(::integer) ?: break
                if (isUnit) best = unit.toString() + PowerNotation.superscript(power) to i + 1
                break
            }
            if (isUnit) best = unit.toString() to i + 1
        }
        return best
    }

    /** "P_{aCO_2}" → "PaCO2", "HCO_3^-" → "HCO3-"; null if it is not one plain term. */
    private fun plain(node: Node): String? = when (node) {
        is Node.Letter -> node.shown.takeIf { it.length == 1 && LatexParser.isAsciiLetter(it[0]) }
        is Node.Number -> node.text.takeIf { t -> t.all { it.isDigit() } }
        is Node.Text -> node.text.trim().takeIf { t -> t.isNotEmpty() && t.all { it.isLetterOrDigit() } }
        is Node.Chem -> node.formula + node.charge
        is Node.Row -> node.items.filter { it !is Node.Space }.map { plain(it) ?: return null }.joinToString("").ifEmpty { null }
        is Node.Script -> {
            val base = plain(node.base)
            val sub = if (node.sub == null) "" else plain(node.sub)
            val sup = if (node.sup == null) "" else charge(node.sup)
            if (base == null || sub == null || sup == null) null else base + sub + sup
        }
        else -> null
    }

    /** "2+", "-": a charge, not a power. */
    private fun charge(node: Node): String? {
        val items = if (node is Node.Row) unwrap(node) else listOf(node)
        val sign = when ((items.lastOrNull() as? Node.Op)?.shown) { "+" -> "+"; "−" -> "-"; else -> return null }
        return when (items.size) {
            1 -> sign
            2 -> (items[0] as? Node.Number)?.let { it.text + sign }
            else -> null
        }
    }

    // ---- Parts -----------------------------------------------------------------------------------

    private fun single(node: Node): String = when (node) {
        is Node.Letter -> GUARD + if (node.shown == "a") "A" else node.spoken
        is Node.Number -> node.text
        // \text{-} is the hyphen in "end-diastolic".
        is Node.Text -> if (node.text.trim() == "-") "" else node.text
        is Node.Chem -> chemical(node)
        is Node.Accent -> words(node.body) + " " + node.spoken
        is Node.Row -> words(node)
        // row() handles all others; a bracket that is still alone has no clear meaning.
        else -> throw UnsupportedLatexException("unexpected part of an equation")
    }

    private fun chemical(node: Node.Chem): String =
        CHEM_PART.findAll(node.formula).joinToString(" ") { it.value } + when (node.charge.lastOrNull()) {
            '+' -> " ${node.charge.dropLast(1)} plus"
            '-' -> " ${node.charge.dropLast(1)} minus"
            else -> ""
        }

    private fun script(node: Node.Script, next: Node?): String {
        val sup = node.sup
        if (sup != null && node.sub == null) {
            integer(sup)?.let { power ->
                val isUnit = node.base is Node.Text && PowerNotation.isUnit(node.base.text.trim())
                // PowerNotation speaks these: "10⁻⁵", "kg⁻¹".
                if (isTen(node.base) || isUnit) return plain(node.base) + PowerNotation.superscript(power)
            }
        }
        val base = plain(Node.Script(node.base, node.sub, null))?.let(::known) ?: buildString {
            append(if (node.base is Node.Group) group(node.base, null, false, false) else words(node.base))
            if (node.sub != null) append(' ').append(subscript(node.sub))
        }
        return if (sup == null) base else base + " " + power(sup, next)
    }

    private fun isTen(node: Node) = (only(node) as? Node.Number)?.text == "10"

    private fun subscript(node: Node): String {
        plain(node)?.let { text ->
            known(text)?.let { return it }
            if (text.all { it.isDigit() }) return text
            val isWord = text.length >= 3 && text.all { it.isLowerCase() } && text.any { it in "aeiouy" }
            if (isWord) return text
            // A longer subscript can hold a known term: "V_{dCO_2}".
            if (text.none { it.isDigit() } || text.length <= 2) {
                return Regex("""\d+|\p{L}""").findAll(text).joinToString(" ") { GUARD + it.value.uppercase() }
            }
        }
        return if (isHalf(node)) "half" else words(node)
    }

    private fun isHalf(node: Node): Boolean {
        (only(node) as? Node.Frac)?.let { return plain(it.top) == "1" && plain(it.bottom) == "2" }
        val items = (node as? Node.Row)?.let(::unwrap) ?: return false
        return items.size == 3 && plain(items[0]) == "1" && (items[1] as? Node.Op)?.shown == "/" && plain(items[2]) == "2"
    }

    private fun power(sup: Node, next: Node?): String {
        when (integer(sup)) {
            "2" -> return "squared"
            "3" -> return "cubed"
        }
        when (val symbol = only(sup)) {
            is Node.Op -> return if (symbol.shown == "×") "star" else symbol.spoken
            else -> {}
        }
        charge(sup)?.let { return it.dropLast(1) + if (it.endsWith("+")) " plus" else " minus" }
        val end = if (terms(sup) > 1 && !endsTerm(next)) ", end of power," else ""
        return "to the power of " + words(sup) + end
    }

    /** "-5" for {-5}; null for anything that is not a whole number. */
    private fun integer(node: Node): String? {
        val items = if (node is Node.Row) unwrap(node) else listOf(node)
        val number = (items.lastOrNull() as? Node.Number)?.text?.takeIf { t -> t.all { it.isDigit() } } ?: return null
        return when {
            items.size == 1 -> number
            items.size == 2 && (items[0] as? Node.Op)?.shown == "−" -> "-$number"
            else -> null
        }
    }

    private fun function(node: Node.Func, sub: Node?, sup: Node?, next: Node?): String {
        val of = if (next == null) "" else " of"
        return when (node.shown) {
            "Σ", "∏", "∫" ->
                node.spoken + (sub?.let { " from " + words(it) } ?: "") + (sup?.let { " to " + words(it) } ?: "") + of
            "lim" -> node.spoken + (sub?.let { " as " + words(it).replace("leads to", "approaches") } ?: "") + of
            else -> {
                if (sup != null && integer(sup) != "2") throw UnsupportedLatexException("power of ${node.shown}")
                node.spoken + (sub?.let { " base " + words(it) } ?: "") + (if (sup != null) " squared" else "") + of
            }
        }
    }

    private fun group(node: Node.Group, before: Node?, afterFactor: Boolean, bare: Boolean): String {
        val inner = words(node.body)
        val content = unwrap(node.body)
        val times = if (afterFactor) "times " else ""
        // "[...]" is the gap of a cloze card.
        if (content.isNotEmpty() && content.all { (it as? Node.Op)?.shown in setOf(".", "…") }) return "blank"
        if (node.open == "|" || node.close == "|") {
            if (node.open != node.close) throw UnsupportedLatexException("evaluation bar")
            return "$times the absolute value of $inner,"
        }
        // "[HCO_3^-]" is read as normal card text reads it: "bicarbonate".
        if (node.open == "[" && plain(node.body) != null) return times + inner
        val only = content.singleOrNull()
        if (before is Node.Letter && only is Node.Letter && only.shown in setOf("t", "x")) return "of $inner"
        if (bare) return inner
        return "$times open bracket $inner close bracket"
    }

    private fun fraction(node: Node.Frac, afterOther: Boolean, next: Node?): String {
        NUMERIC_FRACTIONS[plain(node.top) to plain(node.bottom)]?.let { return it }
        val top = words(node.top)
        val bottom = words(node.bottom)
        val longTop = terms(node.top) > 1
        val longBottom = terms(node.bottom) > 1
        val end = if ((longBottom && next != null) || !endsTerm(next)) ", end of fraction," else ""
        return when {
            longTop -> (if (afterOther) "the fraction, " else "") + top + ", all over, " + bottom + end
            longBottom -> "$top over, $bottom$end"
            else -> "$top over $bottom$end"
        }
    }

    private fun root(node: Node.Root, next: Node?): String {
        val name = when (val index = node.index?.let { tidy(words(it)) }) {
            null, "2" -> "the square root of "
            "3" -> "the cube root of "
            else -> "root $index of "
        }
        val items = unwrap(node.body)
        return name + words(node.body) + if (next != null && items.size > 1) ", end of root," else ""
    }

    /** The number of parts that are added, subtracted or compared; a nested fraction counts too. */
    private fun terms(node: Node): Int {
        val items = unwrap(node)
        val inside = items.withIndex().count { (i, it) -> i > 0 && it is Node.Op && it.shown != "×" && it.shown != "·" && it.shown != "°" }
        return 1 + inside + items.count { it is Node.Frac }
    }

    internal companion object {
        /** Word joiner: invisible, not a space, not a letter. MedicalTextCleaner removes it at the end. */
        const val GUARD = "\u2060"

        private const val MAX_TERM = 12
        private val WORD = Regex("""(?:[A-Z][a-z]{3,}|[a-z]{3,})(?![A-Za-z])""")
        /** Lower-case words that are too short to be sure of from their length. */
        private val SHORT_WORDS = setOf(
            "age", "end", "area", "body", "dose", "drug", "flow", "free", "load", "mass", "peak", "rate", "time", "urea"
        )
        /** Short forms at the start of a name, said as one syllable: "Osm_{calc}", "UmbBF", "MetHb". */
        private val SHORT_NAMES = Regex("""(?:Osm|Umb|Met)(?![a-z])""")
        private val SPACES = Regex("""\s+""")
        private val SPACE_BEFORE_COMMA = Regex("""\s+([,.])""")
        private val COMMAS = Regex(""",(?:\s*,)+""")
        private val COMMA_DOT = Regex(""",\s*\.""")
        private val CHEM_PART = Regex("""[A-Z][a-z]?|[a-z]+|\d+""")
        private val TEMPERATURES = mapOf("C" to "Celsius ", "F" to "Fahrenheit ")
        private val NUMERIC_FRACTIONS = mapOf(
            ("1" to "2") to "one half", ("1" to "3") to "one third", ("2" to "3") to "two thirds",
            ("1" to "4") to "one quarter", ("3" to "4") to "three quarters"
        )

        /** Terms that are safe to recognise in an equation, but not on the list for normal text. */
        private val TERMS: Map<String, String> = mapOf(
            "CO2" to "CO2", "O2" to "O2", "N2" to "N2", "H2O" to "H2O", "N2O" to "N2O", "H2CO3" to "H2CO3", "HCO3" to "HCO3",
            "pH" to "pH", "pKa" to "p K A", "pKb" to "p K B", "pK" to "p K", "Hb" to "H B",
            "PCO2" to "P C O 2", "PO2" to "P O 2", "PiO2" to "P I O 2", "PETCO2" to "end tidal P C O 2", "PEtCO2" to "end tidal P C O 2",
            "CaO2" to "C A O 2", "CvO2" to "C V O 2", "CcO2" to "C C O 2", "VO2" to "V O 2", "VCO2" to "V C O 2", "DO2" to "D O 2",
            "FeO2" to "F E O 2", "FeCO2" to "F E C O 2", "FACO2" to "alveolar F C O 2", "FAO2" to "alveolar F O 2"
        )
    }
}

/** Writes an equation on one line of normal text, for the car title and the notification. */
internal object EquationText {

    fun write(row: Node.Row): String = write(row.items).replace(Regex("""[ \t]+"""), " ").replace(" ,", ",").trim()

    private fun write(items: List<Node>): String {
        val out = StringBuilder()
        for ((i, node) in items.withIndex()) {
            out.append(
                when (node) {
                    is Node.Op -> when {
                        node.shown in setOf(",", ";") -> node.shown + " "
                        node.shown in setOf(".", "!", "°", "′", "…") -> node.shown
                        node.shown == "/" -> "/"
                        node.shown == "−" && items.take(i).lastOrNull { it !is Node.Space }.let { it == null || it is Node.Op } -> node.shown
                        else -> " ${node.shown} "
                    }
                    else -> one(node)
                }
            )
        }
        return out.toString()
    }

    private fun one(node: Node): String = when (node) {
        is Node.Row -> write(node.items)
        is Node.Letter -> node.shown
        is Node.Number -> node.text
        is Node.Text -> node.text
        is Node.Chem -> node.formula + (PowerNotation.superscript(node.charge) ?: node.charge)
        is Node.Op -> write(listOf(node))
        is Node.Func -> " " + node.shown + " "
        is Node.Frac -> {
            val top = one(node.top)
            val bottom = one(node.bottom)
            if (top == "1" && bottom == "2") "½" else " ${enclose(node.top, top, isBottom = false)} / ${enclose(node.bottom, bottom, isBottom = true)} "
        }
        is Node.Root -> (node.index?.let { PowerNotation.superscript(one(it)) } ?: "") + "√" + enclose(node.body, one(node.body), isBottom = true)
        is Node.Accent -> one(node.body).trim().let { if (it.length == 1) it + node.mark else it + node.mark }
        is Node.Group -> node.open + one(node.body).trim() + node.close
        is Node.Bracket -> node.text
        is Node.Break -> "\n"
        is Node.Space -> " "
        is Node.Script -> {
            val sub = node.sub?.let { one(it).trim().replace("1/2", "½") } ?: ""
            val sup = node.sup?.let { one(it).trim() }
            val isFunction = node.base is Node.Func
            val base = (if (isFunction) " " else "") + one(node.base).trim()
            val end = if (isFunction) " " else ""
            base + (if (sub.contains(' ')) "($sub)" else sub) + when {
                sup == null -> ""
                sup in setOf("°", "′") -> sup
                else -> PowerNotation.superscript(sup) ?: if (sup.length == 1) "^$sup" else "^($sup)"
            } + end
        }
    }

    /** "PaCO2 / R", but "(a + b) / c" and "a / (8ηl)". */
    private fun enclose(node: Node, text: String, isBottom: Boolean): String {
        val items = (node as? Node.Row)?.items?.filter { it !is Node.Space } ?: listOf(node)
        val isClear = when {
            items.any { it is Node.Frac } -> false
            items.size == 1 -> true
            isBottom -> items.all { it is Node.Text || it is Node.Letter && it.shown[0] < '\u0080' || it is Node.Script && it.sup == null }
            else -> items.none { it is Node.Op && it.ends }
        }
        return if (isClear) text.trim() else "(${text.trim()})"
    }
}
