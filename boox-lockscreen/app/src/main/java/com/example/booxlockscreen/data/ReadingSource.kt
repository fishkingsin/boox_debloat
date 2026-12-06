package com.example.booxlockscreen.data

enum class ReaderSource(val prefValue: String) {
    NEOREADER("neoreader"),
    KOREADER("koreader"),
    AUTO("auto");

    companion object {
        fun fromPref(value: String?): ReaderSource =
            entries.firstOrNull { it.prefValue == value } ?: NEOREADER
    }
}

object ReadingProgressResolver {
    fun select(
        source: ReaderSource,
        neoReader: ReadingProgress?,
        koreader: ReadingProgress?,
    ): ReadingProgress? = when (source) {
        ReaderSource.NEOREADER -> neoReader
        ReaderSource.KOREADER -> koreader
        ReaderSource.AUTO -> when {
            neoReader == null -> koreader
            koreader == null -> neoReader
            (koreader.updatedAtMs ?: 0L) > (neoReader.updatedAtMs ?: 0L) -> koreader
            else -> neoReader
        }
    }
}
