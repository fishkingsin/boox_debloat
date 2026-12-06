package com.example.booxlockscreen.data

data class HistoryEntry(val time: Long, val file: String)

data class BookMetadata(val title: String, val percentFinished: Double?, val totalPages: Int?)

object KoreaderLua {
    fun history(history: LuaValue.Table): List<HistoryEntry> {
        val entries = ArrayList<HistoryEntry>()
        var index = 1
        while (true) {
            val table = history.get(index.toString()) as? LuaValue.Table ?: break
            val file = table.string("file")
            if (file != null) {
                entries.add(HistoryEntry(table.number("time")?.toLong() ?: 0L, file))
            }
            index++
        }
        return entries
    }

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
