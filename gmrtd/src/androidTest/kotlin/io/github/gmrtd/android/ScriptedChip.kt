package io.github.gmrtd.android

import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList

/** A [ChipConnection] that answers each C-APDU with [respond] and records what it was sent. */
internal class ScriptedChip(private val respond: (ByteArray) -> ByteArray) : ChipConnection {
    val sent: MutableList<ByteArray> = CopyOnWriteArrayList()

    @Volatile
    var connected = false
        private set

    @Volatile
    var closed = false
        private set

    override val supportsExtendedLength: Boolean = false

    override fun connect() {
        connected = true
    }

    override fun transceive(apdu: ByteArray): ByteArray {
        sent += apdu
        return respond(apdu)
    }

    override fun close() {
        closed = true
    }

    companion object {
        private const val INS_SELECT: Byte = 0xA4.toByte()
        private const val INS_GET_CHALLENGE: Byte = 0x84.toByte()
        private const val INS_EXTERNAL_AUTHENTICATE: Byte = 0x82.toByte()
        private const val P1_SELECT_EF: Byte = 0x02
        private val SW_OK = byteArrayOf(0x90.toByte(), 0x00)
        private val SW_FILE_NOT_FOUND = byteArrayOf(0x6A, 0x82.toByte())
        private val SW_SECURITY_STATUS_NOT_SATISFIED = byteArrayOf(0x63, 0x00)
        private val SW_INS_NOT_SUPPORTED = byteArrayOf(0x6D, 0x00)
        private val random = SecureRandom()

        /**
         * A passport without EF.CardAccess, so gmrtd skips PACE and runs BAC, that refuses BAC's
         * EXTERNAL AUTHENTICATE as a chip does for the wrong MRZ. [onGetChallenge] runs before
         * GET CHALLENGE is answered, and can throw to simulate a lost connection.
         */
        fun refusingBac(onGetChallenge: () -> Unit = {}) = ScriptedChip { apdu ->
            when (apdu[1]) {
                INS_SELECT -> if (apdu[2] == P1_SELECT_EF) SW_FILE_NOT_FOUND else SW_OK
                INS_GET_CHALLENGE -> {
                    onGetChallenge()
                    ByteArray(8).also(random::nextBytes) + SW_OK
                }
                INS_EXTERNAL_AUTHENTICATE -> SW_SECURITY_STATUS_NOT_SATISFIED
                else -> SW_INS_NOT_SUPPORTED
            }
        }

        fun losingConnectionAtGetChallenge() = refusingBac { throw IOException("Tag was lost.") }
    }
}
