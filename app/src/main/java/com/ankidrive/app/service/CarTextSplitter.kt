package com.ankidrive.app.service

/**
 * Android Auto's now-playing screen shows a title (about two lines) and one subtitle line, and
 * truncates each on its own. To show more of a card, the text is split at a word boundary: the
 * first part goes in the title and the rest continues in the subtitle.
 *
 * The split point is conservative so the title is rarely cut short on smaller car screens.
 */
object CarTextSplitter {

    const val DEFAULT_TITLE_CHARS = 70

    data class Lines(val title: String, val subtitle: String)

    fun split(text: String, titleChars: Int = DEFAULT_TITLE_CHARS): Lines {
        // Card text can have line breaks; the car shows a single run of text per field.
        val flat = text.replace(Regex("""\s+"""), " ").trim()
        if (flat.length <= titleChars) return Lines(flat, "")

        // Break after the last space at or before the limit; if a single huge "word" fills the
        // whole limit (e.g. a long URL or formula), cut it there.
        val cut = flat.lastIndexOf(' ', titleChars).takeIf { it >= titleChars / 2 } ?: titleChars
        val title = flat.substring(0, cut).trimEnd()
        val subtitle = flat.substring(cut).trimStart()
        return Lines(title, subtitle)
    }
}
