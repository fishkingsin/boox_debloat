package com.example.booxlockscreen.data

data class HistoryEntry(val time: Long, val file: String)

data class BookMetadata(val title: String, val percentFinished: Double?, val totalPages: Int?)

object KoreaderLua {
    fun history(history: LuaValue.Table): List<HistoryEntry> =
        history.entries
            .mapNotNull { (key, value) ->
                val index = key.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val table = value as? LuaValue.Table ?: return@mapNotNull null
                val file = table.string("file") ?: return@mapNotNull null
                index to HistoryEntry(table.number("time")?.toLong() ?: 0L, file)
            }
            .sortedBy { it.first }
            .map { it.second }

    fun metadata(metadata: LuaValue.Table, fallbackTitle: String): BookMetadata = BookMetadata(
        title = title(metadata, fallbackTitle),
        percentFinished = percent(metadata),
        totalPages = totalPages(metadata),
    )

    private fun title(table: LuaValue.Table, fallbackTitle: String): String {
        val docProps = (table.get("doc_props") as? LuaValue.Table)?.string("title")?.trim()
        if (!docProps.isNullOrEmpty()) return docProps
        val stats = (table.get("stats") as? LuaValue.Table)?.string("title")?.trim()
        if (!stats.isNullOrEmpty()) return stats
        return fallbackTitle.trim()
    }

    private fun percent(table: LuaValue.Table): Double? {
        val value = table.number("percent_finished") ?: table.number("last_percent") ?: return null
        return (if (value <= 1.0) value * 100.0 else value).coerceIn(0.0, 100.0)
    }

    private fun totalPages(table: LuaValue.Table): Int? =
        table.int("doc_pages") ?: (table.get("stats") as? LuaValue.Table)?.int("pages")
}
