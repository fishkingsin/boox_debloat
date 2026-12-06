package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KoreaderLuaTest {

    private val metadata = LuaParser.parse("""
        return {
            ["doc_pages"] = 318,
            ["doc_props"] = { ["title"] = " 目覚めたら最強裝備 ７ " },
            ["percent_finished"] = 0.80188679245283,
            ["stats"] = { ["pages"] = 300, ["title"] = "stats title" },
        }
    """.trimIndent())

    @Test fun historyReturnsEntriesInNumericOrderWithTimeAndFile() {
        val table = LuaParser.parse("""
            return {
                [2] = { ["time"] = 6, ["file"] = "/b.epub" },
                [1] = { ["time"] = 5 },
                [3] = { ["file"] = "/c.epub", ["time"] = 7 },
            }
        """.trimIndent())
        val entries = KoreaderLua.history(table)
        assertEquals(listOf("/b.epub", "/c.epub"), entries.map { it.file })
        assertEquals(listOf(6L, 7L), entries.map { it.time })
    }

    @Test fun metadataPrefersDocPropsThenStatsThenFallback() {
        assertEquals("目覚めたら最強裝備 ７", KoreaderLua.metadata(metadata, "fallback").title)
        assertEquals("stats title", KoreaderLua.metadata(LuaParser.parse("""{ ["stats"] = { ["title"] = "stats title" } }"""), "fallback").title)
        assertEquals("fallback", KoreaderLua.metadata(LuaParser.parse("""{ ["doc_props"] = { ["title"] = "  " } }"""), "fallback").title)
    }

    @Test fun metadataNormalizesFractionsAndClamps() {
        assertEquals(80.188679245283, KoreaderLua.metadata(metadata, "x").percentFinished!!, 1e-9)
        assertEquals(100.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 1.0 }"""), "x").percentFinished!!, 0.0)
        assertEquals(100.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 150 }"""), "x").percentFinished!!, 0.0)
        assertEquals(0.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 0 }"""), "x").percentFinished!!, 0.0)
    }

    @Test fun metadataFallsBackToLastPercentAndStatsPages() {
        val m = KoreaderLua.metadata(LuaParser.parse("""{ ["last_percent"] = 0.25, ["stats"] = { ["pages"] = 12 } }"""), "x")
        assertEquals(25.0, m.percentFinished!!, 0.0)
        assertEquals(318, metadata.int("doc_pages"))
        assertEquals(12, m.totalPages)
    }

    @Test fun metadataLeavesPercentNullWhenTheFileHasNone() {
        assertNull(KoreaderLua.metadata(LuaParser.parse("""{ ["doc_pages"] = 3 }"""), "x").percentFinished)
    }
}
