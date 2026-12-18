package io.github.gmrtd.android

import android.nfc.tech.IsoDep
import java.io.IOException

/** The APDU link to a chip. [IsoDepConnection] in production; scripted chips in tests. */
internal interface ChipConnection {
    val supportsExtendedLength: Boolean

    /** @throws IOException if the chip can't be reached. */
    fun connect()

    /** Sends a complete C-APDU and returns the R-APDU, status word included. @throws IOException */
    fun transceive(apdu: ByteArray): ByteArray

    fun close()
}

internal class IsoDepConnection(private val isoDep: IsoDep) : ChipConnection {
    override val supportsExtendedLength: Boolean
        get() = isoDep.isExtendedLengthApduSupported

    override fun connect() {
        if (!isoDep.isConnected) {
            isoDep.connect()
        }
        // Slow operations, such as RSA Active Authentication on older chips, can take longer than
        // IsoDep's default timeout. 10 s matches GmrtdKit's per-APDU limit on iOS.
        try {
            isoDep.timeout = TRANSCEIVE_TIMEOUT_MILLIS
        } catch (e: IllegalArgumentException) {
            // This controller doesn't accept the value; keep its default.
        }
    }

    override fun transceive(apdu: ByteArray): ByteArray = isoDep.transceive(apdu)

    override fun close() {
        try {
            isoDep.close()
        } catch (e: IOException) {
            // Nothing to release: the tag is gone.
        }
    }

    private companion object {
        const val TRANSCEIVE_TIMEOUT_MILLIS = 10_000
    }
}
