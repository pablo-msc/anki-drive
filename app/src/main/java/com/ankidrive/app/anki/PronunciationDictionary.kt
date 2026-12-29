package com.ankidrive.app.anki

/**
 * The user's own pronunciation fixes, written one per line in Settings:
 *
 *     suxamethonium = sux a meth OH nee um
 *     PaO2 = P little a O 2
 *     # lines starting with # are ignored
 *
 * Matching is by whole word. An entry written all in lower case matches any capitalisation; an
 * entry containing capitals matches only that exact form (so "PAO2" and "PaO2" can differ).
 * Entries are applied before the built-in rules, so they always win.
 */
class PronunciationDictionary private constructor(private val entries: List<Pair<Regex, String>>) {

    val isEmpty: Boolean get() = entries.isEmpty()

    fun apply(text: String): String {
        var result = text
        for ((regex, spoken) in entries) {
            result = regex.replace(result) { spoken }
        }
        return result
    }

    /** Like [apply], but each replacement is held in [placeholders] so later rules can't alter it. */
    fun apply(text: String, placeholders: SpeechPlaceholders): String {
        var result = text
        for ((regex, spoken) in entries) {
            result = regex.replace(result) { placeholders.hold(spoken) }
        }
        return result
    }

    companion object {
        val EMPTY = PronunciationDictionary(emptyList())

        private val SEPARATOR = Regex("""\s*(?:=>|→|=)\s*""")

        fun parse(raw: String?): PronunciationDictionary {
            if (raw.isNullOrBlank()) return EMPTY
            val entries = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val parts = line.split(SEPARATOR, limit = 2)
                    if (parts.size != 2) return@mapNotNull null
                    val word = parts[0].trim()
                    val spoken = parts[1].trim()
                    if (word.isEmpty() || spoken.isEmpty()) null else word to spoken
                }
                // Longest first, so "PaCO2" is replaced before a shorter entry like "CO2".
                .sortedByDescending { it.first.length }
                .map { (word, spoken) ->
                    val options = if (word.any { it.isUpperCase() }) emptySet() else setOf(RegexOption.IGNORE_CASE)
                    Regex("""(?<![\p{L}\p{N}])""" + Regex.escape(word) + """(?![\p{L}\p{N}])""", options) to spoken
                }
                .toList()
            return PronunciationDictionary(entries)
        }

        /** Lines that don't parse, so Settings can point them out. */
        fun invalidLines(raw: String?): List<String> =
            raw.orEmpty().lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .filter { line ->
                    val parts = line.split(SEPARATOR, limit = 2)
                    parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()
                }
                .toList()
    }
}
