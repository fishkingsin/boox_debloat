package com.example.booxlockscreen.data

import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

data class ReadingProgress(
    val title: String,
    val percent: Int?,
    val totalPages: Int?,
    val updatedAtMs: Long? = null,
)

object KoreaderProgress {
    fun sidecarDirs(bookPath: String): List<String> {
        val first = bookPath.substringBeforeLast('.') + ".sdr"
        val legacy = "$bookPath.sdr"
        return if (legacy == first) listOf(first) else listOf(first, legacy)
    }

    fun resolve(root: File): ReadingProgress? {
        val history = readTable(File(root, "koreader/history.lua"))
        if (history != null) {
            for (entry in KoreaderLua.history(history)) {
                resolveEntry(entry)?.let { return it }
            }
        }
        return scan(root)
    }

    private fun resolveEntry(entry: HistoryEntry): ReadingProgress? {
        val suffix = entry.file.substringAfterLast('.', "")
        for (dir in sidecarDirs(entry.file)) {
            val directory = File(dir)
            if (!directory.isDirectory) continue
            val file = metadataFile(directory, suffix) ?: continue
            val table = readTable(file) ?: continue
            val updatedAtMs = entry.time.takeIf { it > 0L }?.let { it * 1000L }
                ?: file.lastModified().takeIf { it > 0L }
            return readingProgress(table, directory.name, updatedAtMs)
        }
        return null
    }

    private fun metadataFile(directory: File, suffix: String): File? {
        if (suffix.isNotEmpty()) {
            val preferred = File(directory, "metadata.$suffix.lua")
            if (preferred.isFile) return preferred
        }
        return directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith("metadata.") && it.name.endsWith(".lua") }
            ?.minByOrNull { it.name }
    }

    private fun readingProgress(
        table: LuaValue.Table,
        sidecarDirName: String,
        updatedAtMs: Long?,
    ): ReadingProgress {
        val fallback = sidecarDirName.removeSuffix(".sdr").substringBeforeLast('.')
        val metadata = KoreaderLua.metadata(table, fallback)
        return ReadingProgress(
            title = metadata.title,
            percent = metadata.percentFinished?.roundToInt(),
            totalPages = metadata.totalPages,
            updatedAtMs = updatedAtMs,
        )
    }

    private fun scan(root: File): ReadingProgress? {
        val candidates = collectCandidates(root).sortedWith(
            compareByDescending<File> { it.lastModified() }.thenBy { it.path },
        )
        for (file in candidates) {
            val table = readTable(file) ?: continue
            return readingProgress(table, file.parentFile?.name.orEmpty(), file.lastModified().takeIf { it > 0L })
        }
        return null
    }

    private fun collectCandidates(root: File): List<File> {
        val candidates = mutableListOf<File>()
        collectMetadata(File(root, "Novels"), 3, candidates)
        collectMetadata(File(root, "Books"), 3, candidates)
        collectMetadata(File(root, "koreader/docsettings"), 10, candidates)
        collectMetadata(File(root, "koreader/hashdocsettings"), 10, candidates)
        root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name.endsWith(".sdr") }
            ?.forEach { dir ->
                dir.listFiles()
                    ?.filter { it.isFile && it.name.startsWith("metadata.") && it.name.endsWith(".lua") }
                    ?.forEach { candidates += it }
            }
        return candidates.distinct()
    }

    private fun collectMetadata(dir: File, levels: Int, into: MutableList<File>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            when {
                child.isFile && child.name.startsWith("metadata.") && child.name.endsWith(".lua") -> into += child
                child.isDirectory && levels > 1 && !child.name.startsWith(".") ->
                    collectMetadata(child, levels - 1, into)
            }
        }
    }

    private fun readTable(file: File): LuaValue.Table? = try {
        LuaParser.parse(file.readText(Charsets.UTF_8))
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
