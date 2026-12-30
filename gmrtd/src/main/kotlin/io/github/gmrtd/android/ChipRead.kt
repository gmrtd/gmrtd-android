package io.github.gmrtd.android

import io.github.gmrtd.mobile.Document
import io.github.gmrtd.mobile.Mobile
import io.github.gmrtd.mobile.MrtdPassword
import io.github.gmrtd.mobile.Reader
import io.github.gmrtd.mobile.ReaderStatus
import io.github.gmrtd.mobile.Transceiver
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

private val NO_BYTES = ByteArray(0)

/** A validated credential and options, ready to read a chip with. */
internal class ReadRequest private constructor(
    val password: MrtdPassword,
    private val options: MrtdReadOptions,
    private val aaChallenge: ByteArray,
) {
    fun configure(reader: Reader, supportsExtendedLength: Boolean) {
        if (options.skipPace) reader.skipPace()
        if (options.allowBacFallbackOnPaceError) reader.allowBacFallbackOnPaceError()
        if (options.requireAuthenticDocument) reader.requireAuthenticDocument()
        if (options.allowCompromisedKeys) reader.allowCompromisedKeys()
        if (options.skipImages) reader.skipImages()
        // Always bound, so the same challenge can be passed back in when the CBOR is verified.
        reader.withAAChallenge(aaChallenge)
        if (options.extendedLength && supportsExtendedLength) reader.setApduMaxLe(MAX_EXTENDED_LE)
    }

    fun result(document: Document): MrtdReadResult {
        val summary = try {
            DocumentSummary.fromJson(document.summaryJson())
        } catch (e: IllegalArgumentException) {
            throw MrtdReadException.SummaryDecodingFailed(e.message, e)
        } catch (e: Exception) {
            throw MrtdReadException.ReadFailed(e.message, e)
        }
        // A read without its CBOR is still usable for display, as in GmrtdKit.
        val cbor = try {
            document.documentExCbor()
        } catch (e: Exception) {
            null
        }
        return MrtdReadResult(cbor, summary, aaChallenge)
    }

    companion object {
        const val AA_CHALLENGE_LENGTH = 8
        private const val MAX_EXTENDED_LE = 65536L
        private val random = SecureRandom()

        /** Checks [credential] and [options] before any NFC work. Blocks on [GmrtdRuntime]. */
        fun prepare(credential: MrtdCredential, options: MrtdReadOptions): ReadRequest {
            val aaChallenge = options.aaChallenge ?: ByteArray(AA_CHALLENGE_LENGTH).also(random::nextBytes)
            if (aaChallenge.size != AA_CHALLENGE_LENGTH) {
                throw MrtdReadException.InvalidAAChallenge()
            }
            val password = try {
                GmrtdRuntime.serialized { credential.toPassword() }
            } catch (e: Exception) {
                throw MrtdReadException.InvalidCredential(e.message, e)
            }
            return ReadRequest(password, options, aaChallenge)
        }
    }
}

/**
 * One read of one chip. Everything a read touches lives here rather than on [MrtdReader], so a
 * read that is cancelled, or outlives its caller, can never reach a later read's chip, callbacks
 * or result.
 */
internal class ChipRead(
    private val connection: ChipConnection,
    private val request: ReadRequest,
    onStatus: (MrtdReadStatus) -> Unit,
) {
    private val cancelled = AtomicBoolean(false)
    private val transceiver = ChipTransceiver(connection, cancelled)
    private val status = StatusForwarder(onStatus)

    /** Stops the read at its next APDU. Safe to call from any thread. */
    fun cancel() {
        cancelled.set(true)
    }

    /** Runs the whole read on the calling thread, which it blocks until the read ends. */
    fun perform(): MrtdReadResult {
        try {
            connect()
            return GmrtdRuntime.serialized {
                // Waiting for the runtime can outlast a cancellation; don't start the read then.
                if (cancelled.get()) throw CancellationException("read cancelled")
                readDocument()
            }
        } finally {
            connection.close()
        }
    }

    private fun connect() {
        try {
            connection.connect()
        } catch (e: IOException) {
            throw MrtdReadException.Interrupted(e.message, e)
        } catch (e: SecurityException) {
            // The Tag is stale: the chip left the field after it was discovered.
            throw MrtdReadException.Interrupted(e.message, e)
        }
    }

    private fun readDocument(): MrtdReadResult {
        val reader = Mobile.newReader(status, transceiver)
        request.configure(reader, connection.supportsExtendedLength)
        val document = try {
            reader.readDocument(request.password, NO_BYTES, NO_BYTES)
        } catch (e: Exception) {
            throw failure(reader, e)
        }
        return request.result(document)
    }

    private fun failure(reader: Reader, error: Exception): MrtdReadException {
        val failure = classifyReadError(error, reader.lastReadError(), transceiver.failure)
        if (failure !is MrtdReadException.NotAuthentic) return failure
        return failure.withRejectedSummary { reader.rejectedDocument()?.summaryJson() }
    }
}

private class ChipTransceiver(
    private val connection: ChipConnection,
    private val cancelled: AtomicBoolean,
) : Transceiver {
    @Volatile
    var failure: Exception? = null
        private set

    override fun transceive(
        cla: Long,
        ins: Long,
        p1: Long,
        p2: Long,
        data: ByteArray?,
        le: Long,
        encodedData: ByteArray?,
    ): ByteArray {
        // gmrtd fails any command whose response is shorter than a status word. Answering with
        // nothing once the read is cancelled, or the connection has failed, ends the read
        // without touching the chip again.
        if (encodedData == null || cancelled.get() || failure != null) return NO_BYTES
        return try {
            connection.transceive(encodedData)
        } catch (e: IOException) {
            fail(e)
        } catch (e: SecurityException) {
            fail(e)
        } catch (e: IllegalStateException) {
            fail(e)
        }
    }

    private fun fail(e: Exception): ByteArray {
        failure = e
        return NO_BYTES
    }
}

private class StatusForwarder(private val onStatus: (MrtdReadStatus) -> Unit) : ReaderStatus {
    override fun status(phase: Long, dataGroup: Long) {
        onStatus(MrtdReadStatus.classify(phase, dataGroup))
    }
}
