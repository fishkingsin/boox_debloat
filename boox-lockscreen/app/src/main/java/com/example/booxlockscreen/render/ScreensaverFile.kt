package com.example.booxlockscreen.render

import android.graphics.Bitmap
import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object ScreensaverFile {
    const val FILE_NAME = "custom_lock.png"
    private val writeLock = Any()

    fun target(root: File = Environment.getExternalStorageDirectory()): File =
        File(File(root, "Pictures"), FILE_NAME)

    fun writeAtomically(target: File, write: (OutputStream) -> Unit) {
        synchronized(writeLock) {
            val tmp = File(target.parentFile, ".${target.name}.tmp")
            try {
                target.parentFile?.mkdirs()
                FileOutputStream(tmp).use { out ->
                    write(out)
                    out.fd.sync()
                }
                try {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (e: AtomicMoveNotSupportedException) {
                    if (!tmp.renameTo(target)) {
                        throw IOException("move failed")
                    }
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
        }
    }

    fun write(bitmap: Bitmap): File {
        val target = target()
        writeAtomically(target) { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw IOException("PNG compression failed")
            }
        }
        return target
    }
}
