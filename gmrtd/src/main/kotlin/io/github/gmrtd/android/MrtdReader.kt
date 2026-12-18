package io.github.gmrtd.android

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Reads MRTD chips (passports and ID cards) with gmrtd: PACE or BAC access control, data group
 * reading, and Active, Chip and Passive Authentication.
 *
 * One read at a time per instance: starting a second read while one is in progress fails with
 * [IllegalStateException]. Each read keeps its own state, so a cancelled or failed read can't
 * affect a later one.
 */
public class MrtdReader {
    private val reading = AtomicBoolean(false)

    /**
     * Waits for a document with NFC reader mode on [activity], then reads it.
     *
     * Call it from the activity's lifecycle scope. Reader mode stays on until the read ends, and
     * Android only applies it while the activity is in the foreground. There's no system NFC
     * sheet on Android, so show your own prompt while this waits, and use [onStatus] for
     * progress. Cancel the calling coroutine to stop waiting or reading: the read stops at its
     * next exchange with the chip.
     *
     * @param onChipConnected called when a chip is detected, e.g. to give haptic feedback.
     * @param onStatus progress updates, delivered in the calling coroutine's context.
     * @throws MrtdReadException on failure; see its subclasses.
     */
    public suspend fun read(
        activity: Activity,
        credential: MrtdCredential,
        options: MrtdReadOptions = MrtdReadOptions(),
        onChipConnected: () -> Unit = {},
        onStatus: (MrtdReadStatus) -> Unit = {},
    ): MrtdReadResult = exclusive {
        val adapter = NfcAdapter.getDefaultAdapter(activity) ?: throw MrtdReadException.NfcNotSupported()
        if (!adapter.isEnabled) throw MrtdReadException.NfcDisabled()
        val request = prepare(credential, options)
        val discovered = CompletableDeferred<Tag>()
        withContext(Dispatchers.Main.immediate) {
            adapter.enableReaderMode(activity, { tag -> discovered.complete(tag) }, READER_MODE_FLAGS, null)
        }
        try {
            val isoDep = IsoDep.get(discovered.await()) ?: throw MrtdReadException.UnsupportedTag()
            onChipConnected()
            readChip(IsoDepConnection(isoDep), request, onStatus)
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                adapter.disableReaderMode(activity)
            }
        }
    }

    /**
     * Reads the document on a chip your app has already discovered, e.g. through its own reader
     * mode callback. Keep reader mode on until this returns. The read connects [isoDep] if it
     * isn't connected yet, and closes it when the read ends.
     *
     * @param onStatus progress updates, delivered in the calling coroutine's context.
     * @throws MrtdReadException on failure; see its subclasses.
     */
    public suspend fun read(
        isoDep: IsoDep,
        credential: MrtdCredential,
        options: MrtdReadOptions = MrtdReadOptions(),
        onStatus: (MrtdReadStatus) -> Unit = {},
    ): MrtdReadResult = read(IsoDepConnection(isoDep), credential, options, onStatus)

    internal suspend fun read(
        connection: ChipConnection,
        credential: MrtdCredential,
        options: MrtdReadOptions,
        onStatus: (MrtdReadStatus) -> Unit,
    ): MrtdReadResult = exclusive {
        readChip(connection, prepare(credential, options), onStatus)
    }

    private inline fun <T> exclusive(block: () -> T): T {
        check(reading.compareAndSet(false, true)) { "A read is already in progress on this MrtdReader" }
        try {
            return block()
        } finally {
            reading.set(false)
        }
    }

    private suspend fun prepare(credential: MrtdCredential, options: MrtdReadOptions): ReadRequest =
        withContext(Dispatchers.Default) { ReadRequest.prepare(credential, options) }

    private suspend fun readChip(
        connection: ChipConnection,
        request: ReadRequest,
        onStatus: (MrtdReadStatus) -> Unit,
    ): MrtdReadResult = coroutineScope {
        val statuses = Channel<MrtdReadStatus>(Channel.UNLIMITED)
        val forwarding = launch {
            for (status in statuses) onStatus(status)
        }
        // A failure thrown straight out of this scope would cancel `forwarding` and drop the
        // statuses it hasn't passed on yet, so it is held until they have all been delivered.
        val outcome = try {
            Result.success(ChipRead(connection, request) { statuses.trySend(it) }.run())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            statuses.close()
        }
        forwarding.join()
        outcome.getOrThrow()
    }

    private companion object {
        const val READER_MODE_FLAGS =
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

        val readExecutor: Executor = Dispatchers.IO.asExecutor()
    }

    /**
     * Runs the blocking read on its own thread. Cancelling returns at once: the read then stops at
     * its next APDU, and its outcome is dropped.
     */
    private suspend fun ChipRead.run(): MrtdReadResult = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        readExecutor.execute {
            continuation.resumeWith(runCatching { perform() })
        }
    }
}
