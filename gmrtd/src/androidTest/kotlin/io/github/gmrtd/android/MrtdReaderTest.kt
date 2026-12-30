package io.github.gmrtd.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** Reads against scripted chips: everything between the NFC link and gmrtd, without a document. */
@RunWith(AndroidJUnit4::class)
class MrtdReaderTest {
    private val mrz = MrtdCredential.Mrz(VALID_TD3)

    private suspend inline fun <reified T : Throwable> readFailure(block: suspend () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw AssertionError("expected ${T::class.simpleName}, got $e", e)
        }
        fail("expected ${T::class.simpleName}, but the read succeeded")
        throw AssertionError()
    }

    @Test
    fun aRefusedBacIsAccessDenied() = runBlocking {
        val chip = ScriptedChip.refusingBac()

        readFailure<MrtdReadException.AccessDenied> { MrtdReader().read(chip, mrz, MrtdReadOptions()) {} }

        assertTrue(chip.closed)
    }

    @Test
    fun aCanWithoutPaceCantBeUsed() = runBlocking {
        readFailure<MrtdReadException.CredentialNotUsable> {
            MrtdReader().read(ScriptedChip.refusingBac(), MrtdCredential.Can("123456"), MrtdReadOptions()) {}
        }
        Unit
    }

    @Test
    fun aLostConnectionIsInterruptedWhateverGmrtdMadeOfIt() = runBlocking {
        val chip = ScriptedChip.losingConnectionAtGetChallenge()

        val error = readFailure<MrtdReadException.Interrupted> { MrtdReader().read(chip, mrz, MrtdReadOptions()) {} }

        assertEquals("Tag was lost.", error.cause?.message)
        // Nothing reaches the chip after the failed exchange.
        assertEquals(0x84.toByte(), chip.sent.last()[1])
        assertTrue(chip.closed)
    }

    @Test
    fun everyOptionReachesGmrtd() = runBlocking {
        val statuses = CopyOnWriteArrayList<MrtdReadStatus>()
        val options = MrtdReadOptions(
            skipPace = true,
            allowBacFallbackOnPaceError = true,
            requireAuthenticDocument = true,
            skipImages = true,
            extendedLength = true,
            aaChallenge = ByteArray(8) { 0x42 },
            allowCompromisedKeys = true,
        )

        readFailure<MrtdReadException.AccessDenied> {
            MrtdReader().read(ScriptedChip.refusingBac(), mrz, options) { statuses.add(it) }
        }

        // skipPace: gmrtd goes straight from EF.CardAccess to BAC.
        assertEquals(listOf(MrtdReadStatus.Connecting, MrtdReadStatus.ReadingCardAccess, MrtdReadStatus.Bac), statuses.toList())
    }

    @Test
    fun invalidInputIsRejectedBeforeTouchingTheChip() = runBlocking {
        val chip = ScriptedChip.refusingBac()

        readFailure<MrtdReadException.InvalidAAChallenge> {
            MrtdReader().read(chip, mrz, MrtdReadOptions(aaChallenge = byteArrayOf(1, 2, 3))) {}
        }
        readFailure<MrtdReadException.InvalidCredential> {
            MrtdReader().read(chip, MrtdCredential.Mrz("not an mrz"), MrtdReadOptions()) {}
        }

        assertFalse(chip.connected)
    }

    @Test
    fun statusesArriveInOrderOnTheCallersThread() = runBlocking {
        val callerThread = Thread.currentThread()
        val statuses = mutableListOf<MrtdReadStatus>()

        readFailure<MrtdReadException.AccessDenied> {
            MrtdReader().read(ScriptedChip.refusingBac(), mrz, MrtdReadOptions()) {
                assertSame(callerThread, Thread.currentThread())
                statuses += it
            }
        }

        assertEquals(
            listOf(MrtdReadStatus.Connecting, MrtdReadStatus.ReadingCardAccess, MrtdReadStatus.Pace, MrtdReadStatus.Bac),
            statuses,
        )
    }

    // The GmrtdKit (iOS) bug this design avoids: a read that outlived its cancellation went on
    // talking to the chip, and could complete the next read with its own result.
    @Test
    fun cancellingStopsTheReadAtItsNextApduAndDropsItsOutcome() = runBlocking {
        val atGetChallenge = CountDownLatch(1)
        val release = CountDownLatch(1)
        val chip = ScriptedChip.refusingBac {
            atGetChallenge.countDown()
            release.await()
        }
        val reader = MrtdReader()
        val outcome = CompletableDeferred<Throwable?>()

        val read = launch(Dispatchers.Default) {
            try {
                reader.read(chip, mrz, MrtdReadOptions()) {}
                outcome.complete(null)
            } catch (e: Throwable) {
                outcome.complete(e)
                throw e
            }
        }
        assertTrue(atGetChallenge.await(60, TimeUnit.SECONDS))
        val sentBeforeCancel = chip.sent.size

        // Returns while the chip is still blocked in GET CHALLENGE.
        withTimeout(5_000) { read.cancelAndJoin() }
        assertTrue(outcome.await() is kotlinx.coroutines.CancellationException)

        release.countDown()
        waitUntil { chip.closed }
        assertEquals(sentBeforeCancel, chip.sent.size)

        // The same reader can read again, and gets its own outcome.
        readFailure<MrtdReadException.AccessDenied> { reader.read(ScriptedChip.refusingBac(), mrz, MrtdReadOptions()) {} }
        Unit
    }

    @Test
    fun aSecondConcurrentReadOnTheSameReaderFails() = runBlocking {
        val atGetChallenge = CountDownLatch(1)
        val release = CountDownLatch(1)
        val reader = MrtdReader()
        val first = async(Dispatchers.Default) {
            runCatching {
                reader.read(ScriptedChip.refusingBac { atGetChallenge.countDown(); release.await() }, mrz, MrtdReadOptions()) {}
            }
        }
        assertTrue(atGetChallenge.await(60, TimeUnit.SECONDS))

        readFailure<IllegalStateException> { reader.read(ScriptedChip.refusingBac(), mrz, MrtdReadOptions()) {} }

        release.countDown()
        assertTrue(first.await().exceptionOrNull() is MrtdReadException.AccessDenied)
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("timed out")
            Thread.sleep(10)
        }
    }

    companion object {
        const val VALID_TD3 = "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<L898902C36UTO7408122F1204159ZE184226B<<<<<10"

        // Loading the CSCA pool takes seconds; do it once, outside the tests' timeouts.
        @BeforeClass
        @JvmStatic
        fun preloadCscaPool() {
            CscaCertPool.preload()
        }
    }
}
