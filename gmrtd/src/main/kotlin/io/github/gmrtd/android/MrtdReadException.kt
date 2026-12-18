package io.github.gmrtd.android

import android.content.Context
import io.github.gmrtd.mobile.Mobile

/**
 * Why [MrtdReader.read] failed. Switch on the type, not on [message]: the message is the
 * underlying gmrtd or Android error, for logs and support, and its wording isn't a stable API.
 */
public sealed class MrtdReadException(message: String?, cause: Throwable?) : Exception(message, cause) {
    /** This device has no NFC hardware. */
    public class NfcNotSupported internal constructor() :
        MrtdReadException("This device doesn't support NFC", null)

    /** NFC is turned off. Ask the user to turn it on, e.g. with `Settings.ACTION_NFC_SETTINGS`. */
    public class NfcDisabled internal constructor() : MrtdReadException("NFC is turned off", null)

    /** The credential is malformed, e.g. an MRZ with the wrong length or check digits. Raised before NFC starts. */
    public class InvalidCredential internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /** [MrtdReadOptions.aaChallenge] isn't exactly 8 bytes. Raised before NFC starts. */
    public class InvalidAAChallenge internal constructor() :
        MrtdReadException("aaChallenge must be exactly 8 bytes", null)

    /** The detected tag doesn't support ISO-DEP (ISO 14443-4), so it can't be an MRTD chip. */
    public class UnsupportedTag internal constructor() : MrtdReadException("Unsupported NFC tag type", null)

    /**
     * The connection to the chip failed, most often because the document or the phone moved.
     * Retrying usually helps. This takes precedence over the other chip errors, since a lost
     * connection can make gmrtd report, for example, a failed PACE.
     */
    public class Interrupted internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /**
     * PACE or BAC was attempted and the chip refused it, most often because the MRZ or CAN
     * doesn't match the document. Retrying with the same credential won't help.
     */
    public class AccessDenied internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /**
     * No access control could run with this credential, so nothing was read. BAC needs the MRZ,
     * so a [MrtdCredential.Can] fails when PACE is skipped, isn't supported, or fails under
     * [MrtdReadOptions.allowBacFallbackOnPaceError].
     */
    public class CredentialNotUsable internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /**
     * [MrtdReadOptions.requireAuthenticDocument] was set and the document isn't verifiably
     * authentic. The chip was read, so retrying won't help.
     *
     * [summary] is the rejected document's summary, e.g. to show the user why it was rejected
     * through [DocumentSummary.passiveAuth]. It is **not** authentic: present it only as a
     * rejected document, never as an accepted one. `null` if it couldn't be retrieved.
     */
    public class NotAuthentic internal constructor(
        message: String?,
        public val summary: DocumentSummary?,
        cause: Throwable?,
    ) : MrtdReadException(message, cause)

    /**
     * The chip answered but the read failed: an unexpected response, a malformed file, or a
     * document gmrtd doesn't support.
     */
    public class ReadFailed internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /**
     * Decoding gmrtd's summary failed: a mismatch between this library's model and the gmrtd
     * version it embeds. That is a bug in this library, not a chip or caller problem.
     */
    public class SummaryDecodingFailed internal constructor(message: String?, cause: Throwable?) :
        MrtdReadException(message, cause)

    /**
     * Built-in English text for this error. It comes from the `gmrtd_error_*` string resources,
     * which an app can override or translate like its own.
     */
    public fun displayMessage(context: Context): String = context.getString(
        when (this) {
            is NfcNotSupported -> R.string.gmrtd_error_nfc_not_supported
            is NfcDisabled -> R.string.gmrtd_error_nfc_disabled
            is InvalidCredential -> R.string.gmrtd_error_invalid_credential
            is UnsupportedTag -> R.string.gmrtd_error_unsupported_tag
            is Interrupted -> R.string.gmrtd_error_interrupted
            is AccessDenied -> R.string.gmrtd_error_access_denied
            is CredentialNotUsable -> R.string.gmrtd_error_credential_not_usable
            is NotAuthentic -> R.string.gmrtd_error_not_authentic
            is InvalidAAChallenge, is ReadFailed, is SummaryDecodingFailed -> R.string.gmrtd_error_read_failed
        },
    )
}

/**
 * Classifies a failed `ReadDocument` from gmrtd's `lastReadError()` code. A failure of the
 * connection itself comes first, whatever gmrtd made of its consequences.
 */
internal fun classifyReadError(error: Exception, readError: Long, connectionFailure: Exception?): MrtdReadException {
    if (connectionFailure != null) {
        return MrtdReadException.Interrupted(connectionFailure.message, connectionFailure).apply { addSuppressed(error) }
    }
    return when (readError) {
        Mobile.READ_ERROR_ACCESS_CONTROL_FAILED -> MrtdReadException.AccessDenied(error.message, error)
        Mobile.READ_ERROR_NO_SECURE_MESSAGING -> MrtdReadException.CredentialNotUsable(error.message, error)
        Mobile.READ_ERROR_DOCUMENT_NOT_AUTHENTIC -> MrtdReadException.NotAuthentic(error.message, null, error)
        else -> MrtdReadException.ReadFailed(error.message, error)
    }
}

/**
 * Attaches the rejected document's summary, from gmrtd's `Reader.RejectedDocument()`: gomobile
 * drops the document that `ReadDocument` returns along with its error.
 */
internal fun MrtdReadException.NotAuthentic.withRejectedSummary(summaryJson: () -> ByteArray?): MrtdReadException.NotAuthentic {
    if (summary != null) return this
    val rejected = try {
        summaryJson()?.let(DocumentSummary::fromJson)
    } catch (e: Exception) {
        null
    } ?: return this
    return MrtdReadException.NotAuthentic(message, rejected, cause)
}
