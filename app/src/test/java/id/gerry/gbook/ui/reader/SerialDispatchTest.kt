package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Proves the engine dispatch contract with real threads, without Android or an emulator. */
class SerialDispatchTest {

    @Test
    fun aBurstFromManyThreadsRunsOneAtATimeOnAWorkerThread() {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "gbook-tts-test")
        }
        val dispatch = SerialDispatch(executor)
        val latch = CountDownLatch(64)
        val callers = Executors.newFixedThreadPool(8)

        repeat(64) {
            callers.execute {
                dispatch.execute {
                    Thread.sleep(1)
                    latch.countDown()
                }
            }
        }

        assertTrue("all commands should finish", latch.await(10, TimeUnit.SECONDS))
        dispatch.flushBarrier()
        val stats = dispatch.stats()
        assertEquals(1, stats.peakConcurrency)
        assertEquals(true, stats.executed >= 64)
        assertEquals(setOf("gbook-tts-test"), stats.threadNames)
        assertFalse(stats.threadNames.contains("main"))
        callers.shutdownNow()
        executor.shutdownNow()
    }

    @Test
    fun statsAreCorrectBeforeAnyWork() {
        val dispatch = SerialDispatch(Executors.newSingleThreadExecutor())
        val stats = dispatch.stats()
        assertEquals(0, stats.peakConcurrency)
        assertEquals(0, stats.executed)
        assertTrue(stats.threadNames.isEmpty())
    }

    /** One no-op task queued behind all previous work, used only as a test barrier. */
    private fun SerialDispatch.flushBarrier() {
        val done = CountDownLatch(1)
        execute { done.countDown() }
        check(done.await(10, TimeUnit.SECONDS)) { "dispatch barrier timed out" }
    }
}
