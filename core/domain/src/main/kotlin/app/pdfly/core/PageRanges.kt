package app.pdfly.core.domain

import app.pdfly.core.model.ToolException
import app.pdfly.core.model.ToolFailure

/** Reads "1-3, 5, 8-" as zero-based page ranges. */
object PageRanges {
    private val part = Regex("""(\d{1,7})?\s*(?:([-–])\s*(\d{1,7})?)?""")

    fun parse(text: String, pageCount: Int): List<IntRange> = text.split(',', ';').map { raw ->
        val match = part.matchEntire(raw.trim()) ?: invalid()
        val (from, dash, to) = match.destructured
        if (from.isEmpty() && to.isEmpty()) invalid()
        val first = from.toIntOrNull() ?: 1
        val last = if (dash.isEmpty()) first else to.toIntOrNull() ?: pageCount
        if (first < 1 || last > pageCount || first > last) invalid()
        first - 1..last - 1
    }

    /** Blank means every page. */
    fun pages(text: String, pageCount: Int): Set<Int> =
        if (text.isBlank()) (0 until pageCount).toSet() else parse(text, pageCount).flatten().toSet()

    private fun invalid(): Nothing = throw ToolException(ToolFailure.INVALID_RANGE)
}
