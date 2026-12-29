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
 *    words that double as medical abbreviations (NO, AS, ALL, MR, CO, PE...), or
 *  - it is one of those, but the words next to it show that it is the English word ([IN_CONTEXT]).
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
        "SP", "SQ", "ST", "SW", "TH", "TR", "TW", "WH", "WR",
        "CHL", "CHR", "PHR", "SCH", "SCHM", "SCHN", "SCL", "SCR", "SHR", "SPH", "SPL", "SPR", "SQU", "STR", "THR", "SCHW"
    )

    /** 6+ letter abbreviations that would otherwise pass the pronounceability test. */
    private val SPELL_OUT = setOf(
        "NSAIDS", "MAOIS", "SSRIS", "SNRIS", "ARDSNET", "HFPEF", "HFREF", "HFMREF",
        "SIADH", "LVEDP", "LVEDV", "RVEDP", "RVEDV", "PCWP", "MRCP", "ERCP"
    )

    /**
     * Words that are also abbreviations, in places where only the word is possible: "has NO effect"
     * (not nitric oxide), "ALL patients" (not the leukaemia). In doubt they stay in capitals.
     */
    private val IN_CONTEXT = listOf(
        Regex(
            """(?<=\b(?:has|have|had|is|are|with|needs?|gives?|contains?|carry|carries|against|but|essentially|rise to)\s)NO""" +
                """(?=\s(?!(?:and|or|is|in|at|by|via|to|as|for|if|from|on|than|synthase|donors?)\b)\p{L})"""
        ),
        Regex("""(?<![\p{L}\p{N}])NO(?=\s(?:ATP|bleeding|respiratory|ventilation|preservative|airflow|evidence|effect|change|difference)\b)"""),
        Regex("""(?<![\p{L}\p{N}])(?<!\b(?:with|has|have|had|acute|childhood|adult)\s)ALL(?=-or-|\s(?!(?:and|or|is|was|in|with|cells?|blasts?)\b)[a-z])"""),
        Regex("""(?<![\p{L}\p{N}])AT(?=\s(?:the|a|an|rest|REST|birth|BIRTH|which|WHICH|what|least|LEAST)\b)"""),
        Regex("""(?<![\p{L}\p{N}])UN(?=-\p{L}{4})"""),
        // Not the noradrenaline transporter.
        Regex("""(?<![\p{L}\p{N}])NET(?=\s(?!(?:and|or|is|in|by|inhibit\w{0,5}|block\w{0,4})\b)\p{L})"""),
        Regex("""(?<![\p{L}\p{N}])HIS(?=[- ](?i:purkinje|bundle)\b)"""),
        Regex("""(?<![\p{L}\p{N}])CIS(?=-)|(?<=\bCIS-)CIS\b""")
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
        "NERVE", "PHASE", "SIGNS", "STAGE", "TYPES", "VALUE", "WATER",
        // Function words, prefixes and emphasis
        "ALFA", "ALONE", "ALONG", "AMONG", "ANTI", "AWAY", "BACK", "BEING", "DAILY", "EITHER",
        "ELSE", "EQUAL", "EXTRA", "HALVE", "HENCE", "KNOWN", "LIKE", "LOTS", "MID", "MULTI",
        "NEWLY", "NON", "NONE", "OFTEN", "ONCE", "PARA", "PLUS", "POST", "PRE", "QUITE", "RARE",
        "RATHER", "SELF", "SEMI", "SINCE", "SOLE", "STILL", "SUB", "THUS", "TWICE", "ULTRA", "USED",
        "USUAL", "VON", "WELL", "WHOLE", "WHOSE", "WITHIN",
        // Adjectives
        "AWAKE", "AXIAL", "BARE", "BASAL", "BASIC", "BLACK", "BLIND", "BLUE", "BLUNT", "BOUND",
        "BRIEF", "BROAD", "CLEAN", "CLEAR", "CLOSE", "COLD", "COOL", "DEAD", "DEEP", "DENSE",
        "DISTAL", "DRY", "DURAL", "EMPTY", "ERECT", "EXACT", "FATAL", "FATTY", "FETAL", "FINAL",
        "FIXED", "FLAT", "FOETAL", "FREE", "FRESH", "FULL", "FUNNY", "FUSED", "GREAT", "GREEN",
        "GREY", "HARD", "HEAVY", "HOT", "IDEAL", "ILIAC", "ILL", "INNER", "LEAN", "LIGHT", "LOCAL",
        "LOOSE", "LOWER", "MILD", "MIXED", "MOTOR", "NASAL", "NEURAL", "NORMAL", "OLDER",
        "OPEN", "ORAL", "OUTER", "OVERT", "PLAIN", "PRONE", "PURE", "QUICK", "QUIET", "RAPID",
        "RED", "RENAL", "ROUND", "SAFE", "SHARP", "SHORT", "SOFT", "SPARE", "STEEP", "TALL",
        "THICK", "THIN", "THIRD", "TIDAL", "TIGHT", "TOTAL", "TOXIC", "ULNAR", "UNCAL", "UPPER",
        "VAGAL", "VITAL", "WARM", "WET", "WHITE", "WIDE", "WIDER", "WORSE", "WRONG", "YOUNG",
        // Verbs
        "ADD", "ADDED", "ALTER", "AVOID", "BEGIN", "BIND", "BINDS", "CROSS", "CUT", "DRAW", "ENTER",
        "FAILS", "FALL", "FALLS", "FED", "FOLD", "GAIN", "GIVE", "GIVEN", "GIVES", "HELP", "KEEP",
        "KICK", "LEAVE", "LIFT", "LOSE", "LOST", "MAKE", "MAKES", "MOVE", "MOVED", "PASS", "RAISE",
        "REACH", "RELAX", "RESET", "REST", "RISE", "RISES", "RUN", "SHIFT", "SHOW", "SHUT", "SLOWS",
        "START", "STATE", "STEAL", "STOP", "TAKE", "TAKEN", "TAKES", "TOUCH", "TREAT", "WIDEN",
        // Card nouns
        "ACIDS", "ADULT", "AGENT", "AMIDE", "AMINE", "AMINO", "ANGLE", "ANION", "ANKLE", "ANODE",
        "AORTA", "APEX", "ARCH", "AREA", "ATOM", "ATONY", "ATRIA", "AXIS", "AXON", "AZOLE", "BAG",
        "BAND", "BATH", "BEACH", "BEAT", "BEATS", "BILE", "BIRTH", "BLOCK", "BODY", "BOLUS",
        "BONES", "BOWEL", "BOX", "BULB", "BURN", "BURST", "CATION", "CAUDA", "CAVA", "CAVAL",
        "CHAIN", "CHAIR", "CHART", "CHEEK", "CHEST", "CHILD", "CLASS", "CLOT", "COCK", "COLIC",
        "COLON", "CORD", "CORE", "COUGH", "COUNT", "CRURA", "CUFF", "CUFFS", "CUP", "CURVE",
        "CYCLE", "DAYS", "DEATH", "DEBT", "DECOY", "DELAY", "DENSA", "DEPTH", "DIET", "DIMER",
        "DONOR", "DOPA", "DOSES", "DRAIN", "DRIFT", "DRUGS", "DUCT", "DURA", "DYAD", "DYE", "EDGE",
        "END", "ERROR", "ESTER", "ETHER", "ETHYL", "FADE", "FEMUR", "FIBRE", "FILUM", "FLAP",
        "FLOOR", "FLUX", "FOCUS", "FORCE", "FOSSA", "FRONT", "FUEL", "FUNNEL", "GAP", "GAUGE",
        "GEL", "GLASS", "GLAND", "GOLD", "GRADE", "GRAFT", "GRAPH", "GROUP", "GUT", "HAEM", "HAIR",
        "HAND", "HANDS", "HEAD", "HEAT", "HERTZ", "HILUM", "HIP", "HORN", "HOST", "HOURS", "HUMAN",
        "IMPAR", "INDEX", "INLET", "INPUT", "ION", "IONS", "JAW", "JET", "JOINT", "JOULE", "KIND",
        "LACK", "LARGER", "LATCH", "LATEX", "LAW", "LAYER", "LEVEL", "LIFE", "LIMB", "LIMIT",
        "LINE", "LINKS", "LIPID", "LIPIDS", "LIPS", "LITRE", "LOBE", "LOCUS", "LOG", "LOOP",
        "LOSER", "LOSS", "LUMEN", "LYTE", "MALE", "MAN", "MASK", "MAST", "MEAL", "MEAN", "MEN",
        "MESNA", "METAL", "METER", "MILK", "MINUTE", "MODE", "MODEL", "MOLE", "MONTH", "MOUTH",
        "MUCUS", "NADIR", "NAIL", "NAVEL", "NECK", "NODE", "NODES", "NOISE", "NOSE", "ONSET",
        "ORDER", "ORGAN", "OUTPUT", "OVALE", "OXIDE", "PADS", "PALMS", "PATCH", "PATH", "PAUSE",
        "PEAK", "PEDIS", "PIECE", "PIN", "PINCH", "PLACE", "PLATE", "PLICA", "POINT", "PORE",
        "POUCH", "POWER", "PROBE", "PULSE", "PUMP", "PUPIL", "RADIUS", "RANGE", "RANK", "RATES",
        "RATIO", "RECTA", "RENIN", "RIDGE", "RIGOR", "RISKS", "ROOF", "ROOM", "ROOT", "ROOTS",
        "SAC", "SALTS", "SCALE", "SCORE", "SERUM", "SET", "SEX", "SHAPE", "SHOCK", "SHUNT",
        "SIGNAL", "SINE", "SINK", "SINUS", "SIZE", "SLEEP", "SLIT", "SLOPE", "SODA", "SOUND",
        "SOYA", "SPACE", "SPASM", "SPEED", "SPINE", "SPLAY", "STAT", "STEP", "STORE", "STRIP",
        "SUGAR", "SURGE", "SWEAT", "TABLE", "TASTE", "TERM", "TERMS", "TESTS", "THUMB", "TILT",
        "TISSUE", "TITIN", "TONE", "TOP", "TRACE", "TRACT", "TRAIN", "TREE", "TRIAD", "TRUNK",
        "TUBE", "TUBES", "ULCER", "UNIT", "UNITS", "URATE", "UREA", "URINE", "UVULA", "VAGUS",
        "VALVE", "VALUES", "VASA", "VEIN", "VEINS", "VENA", "VIRUS", "VIVO", "VITRO", "VOLT",
        "VOLTS", "WATT", "WAVE", "WAVES", "WEEKS", "WIDTH", "WIRE", "WOMAN", "WOMEN", "WOOD",
        "WORDS", "WORT", "WOUND", "XENON", "YEARS", "YOLK", "ZONE", "ZONES",
        // Greek letters
        "ALPHA", "BETA", "GAMMA", "DELTA", "KAPPA", "SIGMA", "THETA", "OMEGA",
        // Names
        "ANREP", "APFEL", "APGAR", "AYRE", "BAIN", "BEER", "BOHR", "BOYLE", "CLARK", "CORI",
        "DISSE", "EATON", "FICK", "GAULT", "GAY", "GIBBS", "HAGEN", "HENRY", "HOFF", "JOHN", "KATZ",
        "KAVA", "KELL", "KETY", "LEWIS", "LEWY", "MINTO", "OHM", "PENAZ", "PUGH", "RAMAN", "REES",
        "RIVA", "ROCCI", "ROTH",
        // Longer words that the sound rules below do not accept
        "LIME", "DOWNSTREAM", "SUPERCILII", "TRIIODOTHYRONINE", "TRIIODOTHYRONINES"
    )

    fun normalize(text: String): String {
        val words = CAPS_TOKEN.replace(text) { m -> if (isWord(m.value)) m.value.lowercase() else m.value }
        // Second, so that the words next to an unclear one are already in lower case.
        return IN_CONTEXT.fold(words) { t, word -> word.replace(t) { it.value.lowercase() } }
    }

    fun isWord(token: String): Boolean {
        val apostrophe = token.indexOfFirst { it == '\'' || it == '’' }
        // "FICK'S" is a word if FICK is one; "GTN'S" is not. All others are contractions.
        if (apostrophe >= 0) return token.substring(apostrophe + 1) != "S" || token == "IT'S" || isWord(token.substring(0, apostrophe))
        if (token in SPELL_OUT) return false
        return token in COMMON_WORDS || (token.length >= 6 && looksPronounceable(token))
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
