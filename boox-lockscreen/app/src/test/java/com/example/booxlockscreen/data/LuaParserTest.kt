package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LuaParserTest {

    private val history = """
        -- /storage/emulated/0/koreader/history.lua
        return {
            [1] = {
                ["time"] = 1795745590,
                ["file"] = "/storage/emulated/0/塵埃記.epub",
            },
            [3] = {
                ["time"] = 1795699439,
                ["file"] = "/storage/emulated/0/koreader/help/quickstart-en-v2026.07.1.html",
            },
        }
    """.trimIndent()

    @Test fun parsesNestedHistoryTableWithIntegerKeys() {
        val table = LuaParser.parse(history)
        assertEquals("/storage/emulated/0/塵埃記.epub", (table.get("1") as LuaValue.Table).string("file"))
        assertEquals(1795745590.0, (table.get("1") as LuaValue.Table).number("time")!!, 0.0)
        assertTrue((table.get("3") as LuaValue.Table).string("file")!!.endsWith(".html"))
        assertTrue(table.get("2") == null)
    }

    @Test fun parsesBooleansNilNegativeNumbersAndArrayItems() {
        val table = LuaParser.parse("""{ -1.5, true, false, nil, name = "x" }""")
        assertEquals(-1.5, table.number("1")!!, 0.0)
        assertEquals(true, (table.get("2") as LuaValue.Bool).value)
        assertEquals(false, (table.get("3") as LuaValue.Bool).value)
        assertTrue(table.get("4") is LuaValue.Nil)
        assertEquals("x", table.string("name"))
    }

    @Test fun bareIdentifierKeysEqualBracketedStringKeys() {
        val table = LuaParser.parse("""{ title = "a", ["title"] = "b" }""")
        assertEquals("a", table.string("title"))
    }

    @Test fun bareIdentifierMayStartWithAKeyword() {
        assertEquals(1.0, LuaParser.parse("""{ truevalue = 1 }""").number("truevalue")!!, 0.0)
    }

    @Test fun decodesLuaPercentQEscapes() {
        val source = """
            return {
                ["t"] = "a\"b\\c\n\226\152\133\
    d",
            }
        """.trimIndent()
        assertEquals("a\"b\\c\n★\nd", LuaParser.parse(source).string("t"))
    }

    @Test fun readsLongBracketStringsWithoutEscapes() {
        val table = LuaParser.parse("""return { ["text"] = [[line "one"\nline two]] }""")
        assertEquals("""line "one"\nline two""", table.string("text"))
    }

    @Test fun throwsOnAnUnterminatedString() {
        assertThrows(IllegalArgumentException::class.java) { LuaParser.parse("""return { ["t"] = "open }""") }
    }
}
