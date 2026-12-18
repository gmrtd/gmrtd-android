package io.github.gmrtd.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConcurrencyTest {
    // Calls distinct gmrtd entry points from many threads at once for a fixed time: the load that
    // crashed the Go runtime on iOS (gmrtd #433, #464). A regression aborts the whole test
    // process rather than failing this test, which fails the run all the same.
    @Test
    fun sustainedConcurrentLoadAcrossEntryPointsDoesNotCrashTheGoRuntime() {
        val cbor = SampleDocument.load().cbor!!
        val validMrz = MrtdReaderTest.VALID_TD3
        val workers = listOf<() -> Unit>(
            { check(isValidMrz(validMrz)) },
            { SampleDocument.load() },
            { DocumentJsonRegenerator.regenerate(cbor) },
            { check(oidDescription("2.23.136.1.1.1").isNotEmpty()) },
            { check(GmrtdVersionInfo.core.isNotEmpty()) },
        )
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        val calls = AtomicInteger()
        val failures = ConcurrentLinkedQueue<Throwable>()

        val threads = workers.flatMap { work ->
            List(THREADS_PER_WORKER) {
                Thread {
                    while (System.nanoTime() < deadline) {
                        try {
                            work()
                        } catch (e: Throwable) {
                            failures += e
                        }
                        calls.incrementAndGet()
                    }
                }
            }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)

        assertEquals(emptyList<Throwable>(), failures.toList())
        assertTrue(calls.get() > 0)
    }

    private companion object {
        const val THREADS_PER_WORKER = 4
    }
}
