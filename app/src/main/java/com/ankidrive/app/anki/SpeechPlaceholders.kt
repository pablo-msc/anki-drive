package com.ankidrive.app.anki

/**
 * Holds finished spoken forms out of the way of the later speech rules. Each one is swapped for
 * a placeholder made of private-use characters (no letters or digits, so no rule matches it),
 * and [restore] puts the spoken forms back at the end. Used for the user's pronunciation fixes
 * and the bundled lexicon, so e.g. a respelling's "OH" is never spelled out as a capital word.
 */
class SpeechPlaceholders {

    private val spokenForms = mutableListOf<String>()

    /** Returns a placeholder for [spoken], or [spoken] itself once the placeholder space is full. */
    fun hold(spoken: String): String {
        if (spokenForms.size >= MAX_PLACEHOLDERS) return spoken
        spokenForms.add(spoken)
        return placeholder(spokenForms.size - 1)
    }

    fun restore(processed: String): String {
        if (spokenForms.isEmpty()) return processed
        var result = processed
        spokenForms.forEachIndexed { i, spoken -> result = result.replace(placeholder(i), spoken) }
        return result
    }

    private companion object {
        const val MAX_PLACEHOLDERS = 0xF00
        fun placeholder(i: Int): String = "" + (0xE100 + i).toChar()
    }
}
