package com.example.booxlockscreen.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ScreensaverFileTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test fun replacesTheTargetAndLeavesNoTempFile() {
        val target = File(tmp.root, "Pictures/custom_lock.png")
        ScreensaverFile.writeAtomically(target) { it.write("old".toByteArray()) }
        ScreensaverFile.writeAtomically(target) { it.write("new".toByteArray()) }
        assertEquals("new", target.readText())
        assertEquals(listOf("custom_lock.png"), target.parentFile!!.list()!!.toList())
    }

    @Test fun aFailedWriteKeepsThePreviousFileIntact() {
        val target = File(tmp.root, "Pictures/custom_lock.png")
        ScreensaverFile.writeAtomically(target) { it.write("old".toByteArray()) }
        assertThrows(IOException::class.java) {
            ScreensaverFile.writeAtomically(target) { out ->
                out.write("partial".toByteArray())
                throw IOException("disk full")
            }
        }
        assertEquals("old", target.readText())
        assertEquals(listOf("custom_lock.png"), target.parentFile!!.list()!!.toList())
    }

    @Test fun createsTheTargetOnFirstUse() {
        val target = File(tmp.root, "a/b/custom_lock.png")
        ScreensaverFile.writeAtomically(target) { it.write(ByteArray(16)) }
        assertEquals(16L, target.length())
    }
}
