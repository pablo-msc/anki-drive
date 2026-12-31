package com.ankidrive.app.anki

/**
 * Regras de leitura em português para cards de Direito: "Art. 5º, XXXV, da CF/88" vira
 * "artigo quinto, inciso 35, da Constituição Federal de 1988". São só regras de texto, sem internet.
 */
object PortugueseSpeech {

    private const val B = """(?<![\p{L}\p{N}])"""
    private const val E = """(?![\p{L}\p{N}])"""

    // ---- Ordinais --------------------------------------------------------------------------

    private val UNITS = listOf("", "primeir", "segund", "terceir", "quart", "quint", "sext", "sétim", "oitav", "non")
    private val TENS = listOf(
        "", "décim", "vigésim", "trigésim", "quadragésim", "quinquagésim",
        "sexagésim", "septuagésim", "octogésim", "nonagésim"
    )

    /** "°" é muito usado no lugar de "º"; só é grau antes de C ou F. */
    private val ORDINAL_MASC = Regex("""$B(\d{1,2})(?:\.?º|°(?!\s?[CF]$E)|o$E)""")
    private val ORDINAL_FEM = Regex("""$B(\d{1,2})(?:\.?ª|a$E)""")

    private fun ordinal(number: String, ending: String): String? {
        val n = number.toIntOrNull()?.takeIf { it in 1..99 } ?: return null
        return listOf(TENS[n / 10], UNITS[n % 10]).filter { it.isNotEmpty() }.joinToString(" ") { it + ending }
    }

    // ---- Algarismos romanos ----------------------------------------------------------------

    private const val ROMAN = """[IVXLC]+"""
    private val ROMAN_VALUES = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100)

    private fun roman(text: String): Int? {
        val values = text.map { ROMAN_VALUES[it] ?: return null }
        val n = values.indices.sumOf { i -> if (i + 1 < values.size && values[i] < values[i + 1]) -values[i] else values[i] }
        return n.takeIf { it > 0 && toRoman(it) == text }
    }

    private fun toRoman(number: Int): String {
        var n = number
        return buildString {
            for ((value, symbol) in listOf(
                100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
            )) while (n >= value) { append(symbol); n -= value }
        }
    }

    private fun romansToNumbers(text: String): String =
        ROMAN_TOKEN.replace(text) { roman(it.value)?.toString() ?: it.value }

    private val ROMAN_TOKEN = Regex("$B$ROMAN$E")

    /** "I", "I e II", "I, II e III", "I a V". */
    private const val ROMAN_LIST = """$ROMAN(?:-[A-Z])?$E(?:(?:\s*,\s*|\s+(?:e|ou|a|ao)\s+)$ROMAN(?:-[A-Z])?$E)*"""

    private val AFTER_WORD = Regex(
        """$B((?:incisos?|títulos?|capítulos?|seção|seções|livros?|anexos?|séculos?|tomos?|partes?|volumes?|classes?)\s+)($ROMAN_LIST)""",
        RegexOption.IGNORE_CASE
    )

    /** "artigo quinto, XXXV": o inciso escrito sem a palavra "inciso". */
    private val AFTER_ARTICLE = Regex(
        """($B(?:artigos?|parágrafos?)\s+(?:\d[\d.]*|único|\p{L}+(?:eir|und|art|int|ext|im|av|on)o)(?:-[A-Z])?(?:\s*,\s*caput)?\s*,\s*)($ROMAN_LIST)"""
    )

    /** Marcador no começo da linha: "II - ...". Só I, V e X, porque "C)" é letra de alternativa. */
    private val LIST_MARK = Regex("""((?:^|[.;:])\s*)([IVX]+)\s*[-–—]\s+""")

    /** Com duas letras ou mais, I, V e X quase nunca são outra coisa. */
    private val PLAIN_ROMAN = Regex("$B[IVX]{2,}$E")

    // ---- Leis e datas ----------------------------------------------------------------------

    private fun year(text: String): String = when {
        text.length == 4 -> text
        text.toInt() >= 30 -> "19$text"
        else -> "20$text"
    }

    /** "Lei nº 8.112/90", "Decreto-Lei 200/67", "Súmula Vinculante 13/2008". */
    private val LAW_YEAR = Regex(
        """$B((?:Lei|Decreto|Emenda|Medida Provisória|Resolução|Portaria|Instrução|Súmula|Tema)(?:[\s-]+\p{L}+){0,3}\s+(?:n\.?[º°o]?\s*)?\d[\d.]*)\s?/\s?(\d{4}|\d{2})$E""",
        RegexOption.IGNORE_CASE
    )

    /** "CPC/15", "CTN/66". */
    private val CODE_YEAR = Regex("""$B([A-Z]{2,6}|Constituição Federal|Código Civil|Código Penal)\s?/\s?(\d{4}|\d{2})$E""")

    // ---- Abreviaturas ----------------------------------------------------------------------

    private fun word(pattern: String, ignoreCase: Boolean = true) =
        Regex(B + pattern, if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())

    private val ABBREVIATIONS: List<Pair<Regex, String>> = listOf(
        Regex("""§§\s*""") to "parágrafos ",
        Regex("""§\s*[úu]n(?:ico|\.)?$E""", RegexOption.IGNORE_CASE) to "parágrafo único",
        Regex("""§\s*""") to "parágrafo ",
        word("""par[áa]?g?\.\s*[úu]n(?:ico|\.)""") to "parágrafo único",
        word("""arts\.?\s*(?=\d)""") to "artigos ",
        word("""art\.?\s*(?=\d)""") to "artigo ",
        word("""incs?\.\s*(?=[IVXLC])""") to "inciso ",
        word("""al\.\s*(?=["“'‘]?[a-z]["”'’]?$E)""") to "alínea ",
        word("""c/c$E""") to "combinado com",
        word("""p/$E""") to "para",
        word("""s/$E""") to "sem",
        word("""c/(?=\s)""") to "com",
        word("""p\.\s?ex\.""") to "por exemplo",
        word("""e\.\s?g\.""") to "por exemplo",
        word("""v\.\s?g\.""") to "por exemplo",
        word("""i\.\s?e\.""") to "isto é",
        word("""ex\.:""") to "exemplo:",
        word("""obs\.?:""") to "observação:",
        word("""etc\.?$E""") to "etcétera",
        word("""vs\.?$E""") to "versus",
        word("""fls?\.\s*(?=\d)""") to "folha ",
        word("""p[áa]gs?\.\s*(?=\d)""") to "página ",
        word("""n\.?\s?[º°]\s*""") to "número ",
        word("""n\.\s*(?=\d)""") to "número ",
        word("""Rel\.\s?Min\.""", false) to "relator ministro",
        word("""Min\.(?=\s+\p{Lu})""", false) to "ministro",
        word("""Rel\.(?=\s+\p{Lu})""", false) to "relator",
        word("""Des\.(?=\s+\p{Lu})""", false) to "desembargador",
        word("""S[úu]m\.""") to "súmula",
        // Só com número, porque sozinhas têm outro sentido (MP é também Ministério Público).
        word("""LC(?=\s+(?:número\s+)?\d)""", false) to "Lei Complementar",
        word("""EC(?=\s+(?:número\s+)?\d)""", false) to "Emenda Constitucional",
        word("""MP(?=\s+(?:número\s+)?\d)""", false) to "Medida Provisória",
        word("""DL(?=\s+(?:número\s+)?\d)""", false) to "Decreto-Lei",
        word("""SV(?=\s+(?:número\s+)?\d)""", false) to "Súmula Vinculante",
        word("""RE(?=\s+(?:número\s+)?\d)""", false) to "recurso extraordinário",
        word("""HC(?=\s+(?:número\s+)?\d)""", false) to "habeas corpus",
        word("""CC(?=\s+(?:número\s+)?\d)""", false) to "conflito de competência",
        word("""REsp$E""", false) to "recurso especial",
        word("""(?:CRFB|CF)$E""", false) to "Constituição Federal",
        word("""CC$E""", false) to "Código Civil",
        word("""CP$E""", false) to "Código Penal"
    )

    // ---- Símbolos --------------------------------------------------------------------------

    private val NUMBER_RANGE = Regex("""(?<![\d/.-])(\d{1,4})\s*[-‐‑‒–—−]\s*(?=\d{1,4}(?![\d/-]|\.\d))""")
    private val POWER = Regex("""(?<=\d)([⁰¹²³⁴⁵⁶⁷⁸⁹]+)""")
    private const val SUPERSCRIPTS = "⁰¹²³⁴⁵⁶⁷⁸⁹"

    private val SYMBOLS = listOf(
        "m²" to " metros quadrados ", "m³" to " metros cúbicos ",
        "°C" to " graus Celsius ", "°" to " graus ",
        "≥" to " maior ou igual a ", "≤" to " menor ou igual a ", ">" to " maior que ", "<" to " menor que ",
        "≠" to " diferente de ", "≈" to " aproximadamente ", "±" to " mais ou menos ",
        "↑" to " aumenta ", "↓" to " diminui ", "×" to " vezes ", "÷" to " dividido por ",
        "→" to ", ", "⇒" to ", ", "➔" to ", ", "←" to ", ", "↔" to ", ",
        "&" to " e ", "—" to ", ", "–" to ", ", "•" to ". ", "*" to " "
    )

    // ---- Palavras em maiúsculas -------------------------------------------------------------

    private val CAPS = Regex("""(?<![\p{L}\p{N}])\p{Lu}{2,}(?![\p{L}\p{N}])""")
    private const val VOWELS = "AEIOUÁÉÍÓÚÂÊÔÃÕÀ"

    /** Palavras curtas comuns; as demais com até 4 letras podem ser siglas (STF, IPTU). */
    private val SHORT_WORDS = setOf(
        "NÃO", "SIM", "SEM", "COM", "SÓ", "NEM", "MAS", "QUE", "SE", "DE", "DO", "DA", "DOS", "DAS", "NO", "NA",
        "NOS", "NAS", "AO", "AOS", "À", "ÀS", "OU", "UM", "UMA", "POR", "PARA", "SER", "SÃO", "TODO", "TODA",
        "CADA", "LEI", "LEIS", "ATO", "ATOS", "DIA", "DIAS", "ANO", "ANOS", "MÊS", "ERRO", "DOLO", "NULO", "NULA",
        "RÉU", "JUIZ", "BEM", "BENS", "FATO", "CASO", "PODE", "DEVE", "CABE", "SEUS", "SUAS", "SEU", "SUA",
        "MAIS", "ATÉ", "APÓS", "ISSO", "ESTA", "ESTE", "ESSA", "ESSE", "TEM", "TER", "FOI", "VIA", "FIM", "MEIO"
    )

    private fun isWord(token: String): Boolean {
        if (token in SHORT_WORDS) return true
        if (token.length < 5 || token.none { it in VOWELS }) return false
        var run = 0
        for (c in token) {
            run = if (c in VOWELS) 0 else run + 1
            if (run >= 4) return false
        }
        return true
    }

    fun expand(input: String): String {
        var text = CAPS.replace(input) { m ->
            if (isWord(m.value) && roman(m.value) == null) m.value.lowercase() else m.value
        }
        for ((regex, spoken) in ABBREVIATIONS) text = regex.replace(text, spoken)
        text = LAW_YEAR.replace(text) { "${it.groupValues[1]} de ${year(it.groupValues[2])}" }
        text = CODE_YEAR.replace(text) { "${it.groupValues[1]} de ${year(it.groupValues[2])}" }
        text = ORDINAL_MASC.replace(text) { ordinal(it.groupValues[1], "o") ?: it.value }
        text = ORDINAL_FEM.replace(text) { ordinal(it.groupValues[1], "a") ?: it.value }
        text = AFTER_WORD.replace(text) { it.groupValues[1] + romansToNumbers(it.groupValues[2]) }
        text = AFTER_ARTICLE.replace(text) {
            val list = romansToNumbers(it.groupValues[2])
            it.groupValues[1] + (if (list.any { c -> c == ',' || c == ' ' }) "incisos " else "inciso ") + list
        }
        text = LIST_MARK.replace(text) { m ->
            roman(m.groupValues[2])?.let { "${m.groupValues[1]}$it, " } ?: m.value
        }
        text = PLAIN_ROMAN.replace(text) { roman(it.value)?.toString() ?: it.value }
        text = NUMBER_RANGE.replace(text, "$1 a ")
        for ((symbol, spoken) in SYMBOLS) text = text.replace(symbol, spoken)
        return POWER.replace(text) { m ->
            " elevado a " + m.value.map { SUPERSCRIPTS.indexOf(it) }.joinToString("")
        }
    }
}
