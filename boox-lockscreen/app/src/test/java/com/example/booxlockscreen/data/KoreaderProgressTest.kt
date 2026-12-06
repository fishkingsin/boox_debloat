package com.example.booxlockscreen.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KoreaderProgressTest {

    @get:Rule
    val root = TemporaryFolder()

    @Test fun skipsHistoryEntriesWithNoSidecarAndReadsTheNextOne() {
        write("koreader/history.lua", history())
        write("Shelf/塵埃記.sdr/metadata.epub.lua", SIDECAR)
        val progress = KoreaderProgress.resolve(root.root)!!
        assertEquals("塵埃記", progress.title)
        assertEquals(0, progress.percent)
        assertEquals(481, progress.totalPages)
        assertEquals(1795745575_000L, progress.updatedAtMs)
    }

    @Test fun sidecarDirsStripsFromTheLastDotLikeKoreader() {
        assertEquals(
            listOf("/a/b/book.sdr", "/a/b/book.epub.sdr"),
            KoreaderProgress.sidecarDirs("/a/b/book.epub"),
        )
        assertEquals(listOf("/a/b.sdr", "/a/b.noext.sdr"), KoreaderProgress.sidecarDirs("/a/b.noext"))
        assertEquals(listOf("/ab/book.sdr"), KoreaderProgress.sidecarDirs("/ab/book"))
    }

    @Test fun readsTheLegacySidecarFolderThatKeepsTheExtension() {
        write("koreader/history.lua", """return { [1] = { ["time"] = 5, ["file"] = "${'$'}ROOT/Elsewhere/book.epub" } }""".replace("${'$'}ROOT", root.root.absolutePath))
        write("Elsewhere/book.epub.sdr/metadata.epub.lua", SIDECAR)
        assertEquals("塵埃記", KoreaderProgress.resolve(root.root)!!.title)
    }

    @Test fun fullPercentIsAKnownValue() {
        write("koreader/history.lua", history())
        write("Shelf/塵埃記.sdr/metadata.epub.lua", """return { ["percent_finished"] = 1.0, ["doc_pages"] = 10 }""")
        val progress = KoreaderProgress.resolve(root.root)!!
        assertEquals(100, progress.percent)
        assertEquals(10, progress.totalPages)
    }

    @Test fun usesTheBookFileNameWhenTheTitleIsBlank() {
        write("koreader/history.lua", history())
        write("Shelf/塵埃記.sdr/metadata.epub.lua", SIDECAR.replace(" 塵埃記 ", "   "))
        assertEquals("塵埃記", KoreaderProgress.resolve(root.root)!!.title)
    }

    @Test fun scansBoundedFoldersWhenHistoryHasNothingReadable() {
        val newer = write("Novels/z.sdr/metadata.epub.lua", SIDECAR)
        val older = write("Books/x/y.sdr/metadata.pdf.lua", SIDECAR.replace(" 塵埃記 ", " older "))
        write("Android/data/deep.sdr/metadata.epub.lua", SIDECAR.replace(" 塵埃記 ", " ignored ")).setLastModified(9_999_999_999_999L)
        older.setLastModified(1_000_000_000_000L)
        newer.setLastModified(1_000_000_999_000L)
        val progress = KoreaderProgress.resolve(root.root)!!
        assertEquals("塵埃記", progress.title)
        assertEquals(1_000_000_999_000L, progress.updatedAtMs)
    }

    @Test fun ignoresACorruptHistoryFileAndScans() {
        write("koreader/history.lua", """return { ["file" = """)
        write("Books/book.sdr/metadata.epub.lua", """return { ["percent_finished"] = 0.5 }""")
        assertEquals("book", KoreaderProgress.resolve(root.root)!!.title)
    }

    @Test fun fallsBackToSidecarMtimeWhenHistoryTimeIsMissing() {
        write("koreader/history.lua", """return { [1] = { ["file"] = "${'$'}ROOT/Shelf/塵埃記.epub" } }""".replace("${'$'}ROOT", root.root.absolutePath))
        val sidecar = write("Shelf/塵埃記.sdr/metadata.epub.lua", SIDECAR)
        sidecar.setLastModified(1_700_000_000_000L)
        val progress = KoreaderProgress.resolve(root.root)!!
        assertEquals(1_700_000_000_000L, progress.updatedAtMs)
    }

    @Test fun returnsNullOnAnEmptyRoot() {
        assertNull(KoreaderProgress.resolve(root.root))
    }

    private fun write(relativePath: String, text: String): File {
        val file = File(root.root, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(text)
        return file
    }

    private fun history() = HISTORY.replace("${'$'}ROOT", root.root.absolutePath)

    private val HISTORY = """
        return {
            [1] = { ["time"] = 1795745590, ["file"] = "${'$'}ROOT/Shelf/gone.epub" },
            [2] = { ["time"] = 1795745575, ["file"] = "${'$'}ROOT/Shelf/塵埃記.epub" },
        }
    """.trimIndent()

    private val SIDECAR = """
        return {
            ["doc_pages"] = 481,
            ["doc_props"] = { ["title"] = " 塵埃記 " },
            ["percent_finished"] = 0.0020790020790021,
        }
    """.trimIndent()
}
