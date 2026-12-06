package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NeoReaderProgressTest {

    @Test fun parsesProgressTotalPagesAndLastAccess() {
        val progress = NeoReaderProgress.parseRow(
            title = "目覚めたら最強裝備と宇宙船持ちだったので、一戸建て目指して傭兵として自由に生きたい 10",
            name = "fallback.epub",
            progress = "5360/10000",
            extraAttributes = """{"backend":{"total_page":471,"other":true}}""",
            lastAccess = 1_760_000_000_000L,
        )!!
        assertEquals("目覚めたら最強裝備と宇宙船持ちだったので、一戸建て目指して傭兵として自由に生きたい 10", progress.title)
        assertEquals(54, progress.percent)
        assertEquals(471, progress.totalPages)
        assertEquals(1_760_000_000_000L, progress.updatedAtMs)
    }

    @Test fun parsesFullCompletionProgress() {
        val progress = NeoReaderProgress.parseRow(
            title = "Finished Book",
            name = null,
            progress = "10000/10000",
            extraAttributes = """{"backend":{"total_page":320}}""",
            lastAccess = 1_760_000_123_000L,
        )!!
        assertEquals(100, progress.percent)
        assertEquals(320, progress.totalPages)
    }

    @Test fun fallsBackToNameWithExtensionStrippedWhenTitleIsBlank() {
        val progress = NeoReaderProgress.parseRow(
            title = "   ",
            name = "一覺醒來就有了最強裝備跟太空船 決定以自家獨棟建築為目標當傭兵自由過活 10.epub",
            progress = "2500/10000",
            extraAttributes = null,
            lastAccess = 1_760_000_000_000L,
        )!!
        assertEquals("一覺醒來就有了最強裝備跟太空船 決定以自家獨棟建築為目標當傭兵自由過活 10", progress.title)
        assertEquals(25, progress.percent)
        assertNull(progress.totalPages)
    }

    @Test fun toleratesMalformedProgressAndExtraAttributes() {
        val progress = NeoReaderProgress.parseRow(
            title = "Book",
            name = "Book.epub",
            progress = "10/0",
            extraAttributes = "{not-json",
            lastAccess = 0L,
        )!!
        assertEquals("Book", progress.title)
        assertNull(progress.percent)
        assertNull(progress.totalPages)
        assertNull(progress.updatedAtMs)

        val badFraction = NeoReaderProgress.parseRow(
            title = "Book",
            name = null,
            progress = "1/2/3",
            extraAttributes = """{"backend":{"total_page":0}}""",
            lastAccess = -5L,
        )!!
        assertNull(badFraction.percent)
        assertNull(badFraction.totalPages)
        assertNull(badFraction.updatedAtMs)
    }

    @Test fun returnsNullWhenBothTitleAndNameAreMissingOrBlank() {
        assertNull(NeoReaderProgress.parseRow(null, null, "5000/10000", null, 1_000L))
        assertNull(NeoReaderProgress.parseRow("  ", "   ", "5000/10000", null, 1_000L))
    }

    @Test fun readerSourceFromPrefDefaultsUnknownAndNullToNeoReader() {
        assertEquals(ReaderSource.NEOREADER, ReaderSource.fromPref("neoreader"))
        assertEquals(ReaderSource.KOREADER, ReaderSource.fromPref("koreader"))
        assertEquals(ReaderSource.AUTO, ReaderSource.fromPref("auto"))
        assertEquals(ReaderSource.NEOREADER, ReaderSource.fromPref(null))
        assertEquals(ReaderSource.NEOREADER, ReaderSource.fromPref("unknown"))
    }

    @Test fun resolverSelectsAccordingToSourceAndRecency() {
        val neo = ReadingProgress("Neo Book", 40, 200, updatedAtMs = 2_000L)
        val koNewer = ReadingProgress("KO Newer", 60, 300, updatedAtMs = 3_000L)
        val koOlder = ReadingProgress("KO Older", 10, 100, updatedAtMs = 1_000L)
        val koSame = ReadingProgress("KO Same", 20, 100, updatedAtMs = 2_000L)

        assertEquals(neo, ReadingProgressResolver.select(ReaderSource.NEOREADER, neo, koNewer))
        assertEquals(koOlder, ReadingProgressResolver.select(ReaderSource.KOREADER, neo, koOlder))
        assertEquals(koNewer, ReadingProgressResolver.select(ReaderSource.AUTO, neo, koNewer))
        assertEquals(neo, ReadingProgressResolver.select(ReaderSource.AUTO, neo, koOlder))
        assertEquals(neo, ReadingProgressResolver.select(ReaderSource.AUTO, neo, koSame))
        assertEquals(koOlder, ReadingProgressResolver.select(ReaderSource.AUTO, null, koOlder))
        assertEquals(neo, ReadingProgressResolver.select(ReaderSource.AUTO, neo, null))
        assertNull(ReadingProgressResolver.select(ReaderSource.AUTO, null, null))
    }
}
