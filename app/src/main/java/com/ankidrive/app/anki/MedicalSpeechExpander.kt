package com.ankidrive.app.anki

/**
 * Rewrites medical notation into the words a clinician would say, so the (offline) TTS voice
 * doesn't read "mg" as "m g", "Na+" as "N A plus" or "IV" as "four". Everything here is plain
 * text rules: no network, no extra voice data.
 *
 * Runs on text with tags and entities already removed, before symbols such as µ are turned
 * into words (so "µg" is still one unit).
 */
object MedicalSpeechExpander {

    private const val NOT_ALNUM_BEFORE = """(?<![\p{L}\p{N}])"""
    private const val NOT_ALNUM_AFTER = """(?![\p{L}\p{N}])"""

    // ---- Ions ------------------------------------------------------------------------------

    /** Symbol + charge as written in cards (superscripts are already plain: "Ca²⁺" → "Ca2+"). */
    private val IONS = linkedMapOf(
        "HCO3-" to "bicarbonate", "HCO3−" to "bicarbonate",
        "HPO42-" to "hydrogen phosphate", "H2PO4-" to "dihydrogen phosphate",
        "PO43-" to "phosphate", "SO42-" to "sulfate",
        "NH4+" to "ammonium", "OH-" to "hydroxide", "OH−" to "hydroxide",
        "Na+" to "sodium", "K+" to "potassium", "Li+" to "lithium", "H+" to "H plus",
        "Ca2+" to "calcium", "Ca++" to "calcium", "Mg2+" to "magnesium", "Mg++" to "magnesium",
        "Zn2+" to "zinc", "Cu2+" to "copper",
        "Fe2+" to "ferrous iron", "Fe3+" to "ferric iron",
        "Cl-" to "chloride", "Cl−" to "chloride"
    )

    private val ION_REGEX = Regex(
        NOT_ALNUM_BEFORE + "(" + IONS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")" +
            // The charge sign must end the token: "Cl-channel" is not chloride.
            """(?![\p{L}\p{N}+\-−])"""
    )

    /** "sodium/potassium ATPase" reads better without the slash. */
    private val ION_PAIR_SLASH = Regex("""(sodium|potassium|calcium|chloride|H plus|bicarbonate|magnesium)\s*/\s*(?=sodium|potassium|calcium|chloride|H plus|bicarbonate|magnesium)""")

    // ---- Gas tensions and saturations -------------------------------------------------------

    private val GAS_TERMS = linkedMapOf(
        "PaCO2" to "P A C O 2", "PACO2" to "alveolar P C O 2", "PvCO2" to "P V C O 2",
        "PaO2" to "P A O 2", "PAO2" to "alveolar P O 2", "PvO2" to "P V O 2", "PIO2" to "P I O 2",
        "PECO2" to "mixed expired P C O 2",
        "EtCO2" to "end tidal C O 2", "ETCO2" to "end tidal C O 2", "etCO2" to "end tidal C O 2",
        "FiO2" to "F I O 2", "FIO2" to "F I O 2",
        "SpO2" to "S P O 2", "SaO2" to "S A O 2", "SvO2" to "S V O 2", "ScvO2" to "S C V O 2",
        "P50" to "P 50"
    )

    private val GAS_REGEX = Regex(
        NOT_ALNUM_BEFORE + "(" + GAS_TERMS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")" + NOT_ALNUM_AFTER
    )

    // ---- Units -------------------------------------------------------------------------------

    internal data class Unit(val singular: String, val plural: String = singular + "s")

    internal val UNITS = linkedMapOf(
        "mcg" to Unit("microgram"), "µg" to Unit("microgram"), "μg" to Unit("microgram"),
        "ng" to Unit("nanogram"), "mg" to Unit("milligram"), "kg" to Unit("kilogram"), "g" to Unit("gram"),
        "mL" to Unit("millilitre"), "ml" to Unit("millilitre"), "µL" to Unit("microlitre"),
        "dL" to Unit("decilitre"), "L" to Unit("litre"),
        "mmol" to Unit("millimole"), "µmol" to Unit("micromole"), "nmol" to Unit("nanomole"),
        "mEq" to Unit("milliequivalent"), "mOsm" to Unit("milliosmole"),
        "mmHg" to Unit("millimetre of mercury", "millimetres of mercury"),
        "cmH2O" to Unit("centimetre of water", "centimetres of water"),
        "kPa" to Unit("kilopascal"),
        "IU" to Unit("international unit"),
        "mV" to Unit("millivolt"), "ms" to Unit("millisecond"),
        "mm" to Unit("millimetre"), "cm" to Unit("centimetre"), "µm" to Unit("micrometre"), "nm" to Unit("nanometre"),
        "kcal" to Unit("kilocalorie"), "kJ" to Unit("kilojoule"),
        "Hz" to Unit("hertz", "hertz"), "kHz" to Unit("kilohertz", "kilohertz"), "MHz" to Unit("megahertz", "megahertz"),
        "bpm" to Unit("beat per minute", "beats per minute"),
        "hr" to Unit("hour"), "hrs" to Unit("hour"), "h" to Unit("hour"),
        "min" to Unit("minute"), "mins" to Unit("minute"),
        "sec" to Unit("second"), "s" to Unit("second"),
        "%" to Unit("percent", "percent")
    )

    private val UNIT_ALT = UNITS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    /** A unit, optionally followed by "/unit" parts: "mg", "mcg/kg/min", "mL/kg/h". */
    private val COMPOUND_UNIT = """(?:$UNIT_ALT)(?:\s?/\s?(?:$UNIT_ALT))*"""

    /** After a number: "5 mg", "0.5mcg/kg/min", "120/80 mmHg", "21%". */
    private val NUMBER_UNIT_REGEX = Regex("""(\d+(?:[.,]\d+)?)[ \t]{0,2}($COMPOUND_UNIT)(?![\p{L}\p{N}])""")

    /** Without a number, only units that can't be mistaken for anything else. */
    private val STANDALONE_UNIT_REGEX = Regex(
        NOT_ALNUM_BEFORE +
            """((?:mmHg|cmH2O|kPa|mEq|mOsm|mmol|mcg)(?:\s?/\s?(?:$UNIT_ALT))*|(?:mg|mL|ml|g|kg|mcg|µg|μg|IU|mmol)(?:\s?/\s?(?:$UNIT_ALT))+)""" +
            NOT_ALNUM_AFTER
    )

    // ---- Abbreviations ----------------------------------------------------------------------

    private val ABBREVIATIONS = listOf(
        Regex("""(?<![\p{L}])e\.g\.(?=\s|,|$)""", RegexOption.IGNORE_CASE) to "for example",
        Regex("""(?<![\p{L}])i\.e\.(?=\s|,|$)""", RegexOption.IGNORE_CASE) to "that is",
        Regex("""(?<![\p{L}])cf\.(?=\s)""") to "compare",
        Regex("""(?<![\p{L}])etc\.""") to "et cetera",
        Regex("""(?<![\p{L}])approx\.?(?![\p{L}])""") to "approximately",
        Regex("""(?<![\p{L}])vs\.?(?![\p{L}])""") to "versus",
        Regex("""(?<![\p{L}])w/o(?![\p{L}])""") to "without",
        Regex("""(?<![\p{L}])w/(?=\s)""") to "with",
        Regex("""~\s?(?=[-−+]?\d)""") to "approximately ",
        // Dosing frequency (lower or upper case).
        Regex("""(?<![\p{L}])(?:bd|BD|bid|BID)(?![\p{L}])""") to "twice daily",
        Regex("""(?<![\p{L}])(?:tds|TDS|tid|TID)(?![\p{L}])""") to "three times daily",
        Regex("""(?<![\p{L}])(?:qid|QID|qds|QDS)(?![\p{L}])""") to "four times daily",
        Regex("""(?<![\p{L}])(?:prn|PRN)(?![\p{L}])""") to "as needed",
        Regex("""(?<![\p{L}])nocte(?![\p{L}])""", RegexOption.IGNORE_CASE) to "at night",
        Regex("""(?<![\p{L}])mane(?![\p{L}])""", RegexOption.IGNORE_CASE) to "in the morning"
    )

    /**
     * "IV" is intravenous, except as a Roman numeral after words like "type", "class" or
     * "factor" ("type IV hypersensitivity", "CN IV").
     */
    private val IV_REGEX = Regex(
        """(?<!(?:[Tt]ype|[Cc]lass|[Gg]rade|[Ff]actor|[Ss]tage|[Pp]hase|CN|[Nn]erve|[Ll]ead|[Gg]roup|[Cc]omplex|[Ll]evel)\s)(?<![\p{L}\p{N}])IV(?![\p{L}\p{N}])"""
    )

    /** Whether [expand] has its own words for exactly this term, e.g. "PaCO2" or "HCO3-". */
    internal fun isKnownTerm(term: String): Boolean = term in GAS_TERMS || term in IONS

    fun expand(input: String): String {
        var text = input
        text = ION_REGEX.replace(text) { m -> " " + (IONS[m.value] ?: m.value) + " " }
        text = ION_PAIR_SLASH.replace(text, "$1 ")
        text = GAS_REGEX.replace(text) { m -> GAS_TERMS[m.value] ?: m.value }
        text = NUMBER_UNIT_REGEX.replace(text) { m ->
            val number = m.groupValues[1]
            "$number ${spokenUnit(m.groupValues[2], singular = number == "1")}"
        }
        text = STANDALONE_UNIT_REGEX.replace(text) { m -> spokenUnit(m.value, singular = false) }
        for ((regex, spoken) in ABBREVIATIONS) {
            text = regex.replace(text, spoken)
        }
        text = IV_REGEX.replace(text, "I V")
        return text
    }

    /** "mcg/kg/min" → "micrograms per kilogram per minute". */
    private fun spokenUnit(compound: String, singular: Boolean): String {
        val parts = compound.split('/').map { it.trim() }
        val first = UNITS[parts[0]] ?: return compound
        val head = if (singular) first.singular else first.plural
        val rest = parts.drop(1).map { UNITS[it]?.singular ?: it }
        return (listOf(head) + rest.map { "per $it" }).joinToString(" ")
    }
}
