package com.example.booxlockscreen.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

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

        assertThrows(IllegalStateException::class.java) {
            ScreensaverFile.writeAtomically(target) { out ->
                out.write("partial".toByteArray())
                throw IllegalStateException("unexpected failure")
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

    @Test fun concurrentWritesKeepTargetIntactAndLeaveNoTempFile() {
        val target = File(tmp.root, "Pictures/custom_lock.png")
        val chunkA = "A".repeat(2048).toByteArray()
        val chunkB = "B".repeat(2048).toByteArray()
        val payloadA = chunkA + chunkA
        val payloadB = chunkB + chunkB
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())

        fun spawnWriter(chunk: ByteArray): Thread = thread(start = true) {
            try {
                ready.countDown()
                assertTrue(start.await(5, TimeUnit.SECONDS))
                repeat(40) {
                    ScreensaverFile.writeAtomically(target) { out ->
                        out.write(chunk)
                        Thread.yield()
                        out.write(chunk)
                    }
                    val observed = target.readBytes()
                    if (!observed.contentEquals(payloadA) && !observed.contentEquals(payloadB)) {
                        errors.add(AssertionError("corrupted payload of length ${observed.size}"))
                    }
                }
            } catch (t: Throwable) {
                errors.add(t)
            }
        }

        val threadA = spawnWriter(chunkA)
        val threadB = spawnWriter(chunkB)
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        start.countDown()
        threadA.join(10_000)
        threadB.join(10_000)

        assertFalse(threadA.isAlive)
        assertFalse(threadB.isAlive)
        assertEquals(emptyList<Throwable>(), errors)
        val finalBytes = target.readBytes()
        assertTrue(finalBytes.contentEquals(payloadA) || finalBytes.contentEquals(payloadB))
        assertEquals(listOf("custom_lock.png"), target.parentFile!!.list()!!.toList())
    }
}
