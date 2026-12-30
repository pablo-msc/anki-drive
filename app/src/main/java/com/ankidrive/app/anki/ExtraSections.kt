package com.ankidrive.app.anki

/**
 * Divides a long Extra into its main sections, so that the car can read them one after the other,
 * go to the next one, and continue at the same one after a pause.
 *
 * A section is an item of the outermost list that starts with a heading in bold type:
 * `<li><b>Bicarbonate</b> <ul>…</ul></li>`. An item without a heading belongs to the section before it.
 */
object ExtraSections {

    data class Section(val title: String, val html: String)

    private const val MIN_LENGTH = 600
    private val ANY_TAG = Regex("""<[^>]+>""")
    private val LIST_TAG = Regex("""<(/?)(ul|ol|li)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val HEADING = Regex("""^<li\b[^>]*>\s*<(b|strong)\b[^>]*>(.*?)</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Empty if [html] is short or does not have at least two sections: then it is one text. */
    fun split(html: String): List<Section> {
        if (ANY_TAG.replace(html, "").length < MIN_LENGTH) return emptyList()

        val starts = mutableListOf<Pair<Int, String>>()
        var lists = 0
        for (tag in LIST_TAG.findAll(html)) {
            val closes = tag.groupValues[1].isNotEmpty()
            when {
                !tag.groupValues[2].equals("li", ignoreCase = true) -> lists += if (closes) -1 else 1
                !closes && lists == 1 -> HEADING.find(html.substring(tag.range.first))?.let {
                    starts += tag.range.first to MedicalTextCleaner.cleanForDisplay(it.groupValues[2]).trimEnd(':', '.', ' ')
                }
            }
        }
        if (starts.size < 2) return emptyList()

        return starts.mapIndexed { i, (start, title) ->
            // Text before the first heading is part of the first section.
            val from = if (i == 0) 0 else start
            Section(title, html.substring(from, starts.getOrNull(i + 1)?.first ?: html.length))
        }
    }
}
