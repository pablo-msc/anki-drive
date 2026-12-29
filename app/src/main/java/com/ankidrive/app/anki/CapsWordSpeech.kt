package com.ankidrive.app.anki

/**
 * TTS engines spell out ALL-CAPS tokens letter by letter, treating them as acronyms. Cards often
 * use capitals for emphasis ("Which current produces PHASE 0", "does NOT cross"), so real words
 * are lower-cased for speech, while abbreviations and receptor names (ECG, NMDA, NSTEMI, GPIIb)
 * stay in capitals so they are still spelled out.
 *
 * A capitalised token becomes a word when:
 *  - it is a contraction (DON'T, ISN'T), or
 *  - it is 6+ letters, looks pronounceable (starts with a valid English consonant cluster,
 *    no 5-consonant run, no Roman-numeral run) and isn't a known abbreviation, or
 *  - it is 2–5 letters and on the list of common English words, which deliberately leaves out
 *    words that double as medical abbreviations (NO, AS, ALL, MR, CO, PE...).
 *
 * Only whole tokens are touched: letters next to digits (5HT3, AT1) or lower-case letters
 * (NSAIDs, mAb) are left as written.
 */
object CapsWordSpeech {

    private val CAPS_TOKEN = Regex("""(?<![\p{L}\p{N}'’])[A-Z]{2,}(?:['’][A-Z]{1,2})?(?![\p{L}\p{N}])""")

    private const val VOWELS = "AEIOUY"

    /** Consonant clusters an English word can start with. */
    private val VALID_ONSETS = setOf(
        "", "B", "C", "D", "F", "G", "H", "J", "K", "L", "M", "N", "P", "Q", "R", "S", "T",
        "V", "W", "X", "Z",
        "BL", "BR", "CH", "CL", "CR", "DR", "DW", "FL", "FR", "GL", "GN", "GR", "KL", "KN",
        "KR", "PH", "PL", "PN", "PR", "PS", "PT", "RH", "SC", "SH", "SK", "SL", "SM", "SN",
        "SP", "ST", "SW", "TH", "TR", "TW", "WH", "WR",
        "CHR", "PHR", "SCH", "SCL", "SCR", "SHR", "SPH", "SPL", "SPR", "SQU", "STR", "THR", "SCHW"
    )

    /** 6+ letter abbreviations that would otherwise pass the pronounceability test. */
    private val SPELL_OUT = setOf(
        "NSAIDS", "MAOIS", "SSRIS", "SNRIS", "ARDSNET", "HFPEF", "HFREF", "HFMREF",
        "SIADH", "LVEDP", "LVEDV", "RVEDP", "RVEDV", "PCWP", "MRCP", "ERCP"
    )

    /** Short words that are only ever English words in card text, safe to read aloud. */
    private val COMMON_WORDS = setOf(
        // Function words
        "AN", "BE", "BY", "DO", "GO", "HE", "IF", "IN", "IS", "IT", "OF", "ON", "OR", "SO",
        "TO", "UP", "WE",
        "AND", "ANY", "ARE", "BUT", "CAN", "DID", "FOR", "HAS", "HAD", "HOW", "ITS", "MAY",
        "NOR", "NOT", "NOW", "OFF", "ONE", "OUT", "OWN", "SHE", "THE", "TOO", "TWO", "WAS",
        "WHO", "WHY", "YES", "YET", "YOU",
        "ALSO", "BOTH", "DOES", "DONE", "EACH", "EVEN", "EVER", "FROM", "INTO", "JUST",
        "LESS", "MANY", "MORE", "MOST", "MUCH", "MUST", "NEXT", "ONLY", "ONTO", "OVER",
        "SAME", "SOME", "SUCH", "THAN", "THAT", "THEM", "THEN", "THEY", "THIS", "UPON",
        "VERY", "WERE", "WHAT", "WHEN", "WILL", "WITH", "YOUR",
        "ABOUT", "ABOVE", "AFTER", "AGAIN", "BELOW", "COULD", "EVERY", "FIRST", "LEAST",
        "NEVER", "OTHER", "PRIOR", "SHALL", "THEIR", "THERE", "THESE", "THOSE", "UNDER",
        "UNTIL", "WHERE", "WHICH", "WHILE", "WOULD",
        // Common adjectives / emphasis
        "BAD", "BIG", "FEW", "LOW", "NEW", "OLD",
        "BEST", "DOWN", "FAST", "GOOD", "HIGH", "LAST", "LATE", "LEFT", "LONG", "MAIN",
        "NEAR", "POOR", "SLOW", "TRUE", "WEAK",
        "ACUTE", "EARLY", "FALSE", "LARGE", "MAJOR", "MINOR", "RIGHT", "SMALL", "WORST",
        // Numbers
        "SIX", "TEN", "ZERO", "FOUR", "FIVE", "NINE", "THREE", "SEVEN", "EIGHT",
        // Common card nouns / verbs
        "DAY", "KEY", "GAS", "ACE", "AGE", "AIR", "ARM", "LEG", "EYE", "EAR", "FAT", "USE",
        "ACID", "BASE", "BONE", "CELL", "DOSE", "DRUG", "FLOW", "FORM", "HALF", "HOUR",
        "IRON", "LOAD", "LUNG", "MASS", "NOTE", "PAIN", "PEEP", "RATE", "RISK", "ROLE",
        "SALT", "SIDE", "SIGN", "SITE", "SKIN", "TIME", "TYPE", "WALL", "WEEK", "WORK",
        "YEAR",
        "BLOOD", "BRAIN", "CAUSE", "CELLS", "FEVER", "FLUID", "HEART", "LIVER", "LUNGS",
        "NERVE", "PHASE", "SIGNS", "STAGE", "TYPES", "VALUE", "WATER"
    )

    fun normalize(text: String): String =
        CAPS_TOKEN.replace(text) { m ->
            val token = m.value
            if (isWord(token)) token.lowercase() else token
        }

    fun isWord(token: String): Boolean {
        if (token.contains('\'') || token.contains('’')) return true
        if (token in SPELL_OUT) return false
        if (token.length >= 6) return looksPronounceable(token)
        return token in COMMON_WORDS
    }

    private fun looksPronounceable(token: String): Boolean {
        // Roman numerals inside a name (GPIIB, GPIIBIIIA) mark an abbreviation.
        if (token.contains("II")) return false
        val firstVowel = token.indexOfFirst { it in VOWELS }
        if (firstVowel < 0) return false
        if (token.substring(0, firstVowel) !in VALID_ONSETS) return false
        // Five consonants in a row never happens in an English word ("LENGTHS" has four).
        var run = 0
        for (c in token) {
            run = if (c in VOWELS) 0 else run + 1
            if (run >= 5) return false
        }
        return true
    }
}
