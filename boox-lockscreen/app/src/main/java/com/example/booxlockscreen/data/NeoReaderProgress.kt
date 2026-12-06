package com.example.booxlockscreen.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.roundToInt

object NeoReaderProgress {
    private const val METADATA_URI = "content://com.onyx.content.database.ContentProvider/Metadata"
    private const val COL_TITLE = "title"
    private const val COL_NAME = "name"
    private const val COL_PROGRESS = "progress"
    private const val COL_EXTRA_ATTRIBUTES = "extraAttributes"
    private const val COL_LAST_ACCESS = "lastAccess"
    private const val SORT_ORDER = "$COL_LAST_ACCESS DESC"

    private val PROJECTION = arrayOf(
        COL_TITLE,
        COL_NAME,
        COL_PROGRESS,
        COL_EXTRA_ATTRIBUTES,
        COL_LAST_ACCESS,
    )

    fun parseRow(
        title: String?,
        name: String?,
        progress: String?,
        extraAttributes: String?,
        lastAccess: Long?,
    ): ReadingProgress? {
        val resolvedTitle = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: name?.trim()?.let(::stripExtension)?.takeIf { it.isNotEmpty() }
            ?: return null
        return ReadingProgress(
            title = resolvedTitle,
            percent = parseProgress(progress),
            totalPages = parseTotalPages(extraAttributes),
            updatedAtMs = lastAccess?.takeIf { it > 0L },
        )
    }

    fun resolve(context: Context): ReadingProgress? = try {
        context.contentResolver.query(
            Uri.parse(METADATA_URI),
            PROJECTION,
            null,
            null,
            SORT_ORDER,
        )?.use { cursor ->
            val titleIndex = cursor.getColumnIndex(COL_TITLE)
            val nameIndex = cursor.getColumnIndex(COL_NAME)
            val progressIndex = cursor.getColumnIndex(COL_PROGRESS)
            val extraIndex = cursor.getColumnIndex(COL_EXTRA_ATTRIBUTES)
            val lastAccessIndex = cursor.getColumnIndex(COL_LAST_ACCESS)
            while (cursor.moveToNext()) {
                val parsed = parseRow(
                    title = cursor.stringOrNull(titleIndex),
                    name = cursor.stringOrNull(nameIndex),
                    progress = cursor.stringOrNull(progressIndex),
                    extraAttributes = cursor.stringOrNull(extraIndex),
                    lastAccess = cursor.longOrNull(lastAccessIndex),
                )
                if (parsed != null) return@use parsed
            }
            null
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SQLiteException) {
        null
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot).trim() else name.trim()
    }

    private fun parseProgress(progress: String?): Int? {
        val raw = progress?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = raw.split('/')
        if (parts.size != 2) return null
        val num = parts[0].trim().toDoubleOrNull() ?: return null
        val den = parts[1].trim().toDoubleOrNull() ?: return null
        if (!num.isFinite() || !den.isFinite() || num < 0.0 || den <= 0.0) return null
        return (num * 100.0 / den).roundToInt().coerceIn(0, 100)
    }

    private fun parseTotalPages(extraAttributes: String?): Int? {
        val raw = extraAttributes?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            JSONObject(raw)
                .optJSONObject("backend")
                ?.optInt("total_page", -1)
                ?.takeIf { it > 0 }
        } catch (_: JSONException) {
            null
        }
    }

    private fun Cursor.stringOrNull(index: Int): String? =
        if (index < 0 || isNull(index)) null else getString(index)

    private fun Cursor.longOrNull(index: Int): Long? =
        if (index < 0 || isNull(index)) null else getLong(index)
}
