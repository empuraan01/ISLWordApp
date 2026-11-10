package com.example.islwordapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GestureBufferTest {

    private fun frame(value: Float) = FloatArray(126) { value }

    @Test
    fun framesIgnoredWhenNotRecording() {
        val buffer = GestureBuffer()
        assertFalse(buffer.addFrame(frame(1f)))
        assertEquals(0, buffer.progress())
    }

    @Test
    fun wrongSizedFramesIgnored() {
        val buffer = GestureBuffer()
        buffer.start()
        buffer.addFrame(FloatArray(10))
        assertEquals(0, buffer.progress())
    }

    @Test
    fun finishWithNoFramesIsEmpty() {
        val buffer = GestureBuffer()
        buffer.start()
        assertSame(GestureBuffer.Take.Empty, buffer.finish())
    }

    @Test
    fun finishWithoutStartIsAlreadyFinished() {
        assertSame(GestureBuffer.Take.AlreadyFinished, GestureBuffer().finish())
    }

    @Test
    fun shortRecordingIsZeroPaddedToModelLength() {
        val buffer = GestureBuffer(modelLength = 100)
        buffer.start()
        repeat(30) { buffer.addFrame(frame(it + 1f)) }

        val seq = (buffer.finish() as GestureBuffer.Take.Ready).sequence
        assertEquals(100, seq.size)
        assertEquals(1f, seq[0][0], 0f)
        assertEquals(30f, seq[29][0], 0f)
        assertTrue(seq[30].all { it == 0f })
        assertTrue(seq[99].all { it == 0f })
    }

    @Test
    fun longRecordingKeepsFirstModelLengthFrames() {
        val buffer = GestureBuffer(modelLength = 100, maxFrames = 200)
        buffer.start()
        repeat(150) { buffer.addFrame(frame(it + 1f)) }

        val seq = (buffer.finish() as GestureBuffer.Take.Ready).sequence
        assertEquals(100, seq.size)
        assertEquals(100f, seq[99][0], 0f)
    }

    @Test
    fun safetyCapStopsRecordingButStillDeliversOnce() {
        val buffer = GestureBuffer(maxFrames = 5)
        buffer.start()
        repeat(4) { assertFalse(buffer.addFrame(frame(1f))) }
        assertTrue("5th frame hits the cap", buffer.addFrame(frame(1f)))
        assertFalse(buffer.isRecording)
        assertFalse("no frames after cap", buffer.addFrame(frame(1f)))

        assertTrue(buffer.finish() is GestureBuffer.Take.Ready)
        assertSame(GestureBuffer.Take.AlreadyFinished, buffer.finish())
    }

    @Test
    fun concurrentFinishDeliversExactlyOnce() {
        repeat(200) {
            val buffer = GestureBuffer()
            buffer.start()
            buffer.addFrame(frame(1f))

            val ready = AtomicInteger()
            val go = CountDownLatch(1)
            val pool = Executors.newFixedThreadPool(4)
            repeat(4) {
                pool.execute {
                    go.await()
                    if (buffer.finish() is GestureBuffer.Take.Ready) ready.incrementAndGet()
                }
            }
            go.countDown()
            pool.shutdown()
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
            assertEquals(1, ready.get())
        }
    }

    @Test
    fun startResetsPreviousRecording() {
        val buffer = GestureBuffer()
        buffer.start()
        repeat(10) { buffer.addFrame(frame(1f)) }
        buffer.start()
        assertEquals(0, buffer.progress())
    }
}
