package io.github.gmrtd.android

import androidx.annotation.WorkerThread
import io.github.gmrtd.mobile.Mobile

/** A document re-verified from its CBOR by [DocumentJsonRegenerator.regenerate]. */
public class RegeneratedDocument internal constructor(
    public val summary: DocumentSummary,
    /** gmrtd's full technical JSON for the document and its session. */
    public val technicalJson: String,
)

/** Why [DocumentJsonRegenerator.regenerate] failed. */
public sealed class DocumentJsonRegenerationException(message: String?, cause: Throwable?) : Exception(message, cause) {
    /** gmrtd couldn't verify the CBOR, e.g. it's malformed, or Active Authentication evidence doesn't match the challenge. */
    public class VerificationFailed internal constructor(message: String?, cause: Throwable?) :
        DocumentJsonRegenerationException(message, cause)

    /** gmrtd's technical JSON wasn't valid UTF-8. */
    public class InvalidUtf8 internal constructor(cause: Throwable?) :
        DocumentJsonRegenerationException("technical JSON isn't valid UTF-8", cause)

    /**
     * Decoding gmrtd's summary failed: a mismatch between this library's model and the gmrtd
     * version it embeds, not a verification failure.
     */
    public class SummaryDecodingFailed internal constructor(message: String?, cause: Throwable?) :
        DocumentJsonRegenerationException(message, cause)
}

public object DocumentJsonRegenerator {
    /**
     * Re-verifies a document from its saved CBOR ([MrtdReadResult.cbor]) with gmrtd's verifier,
     * and returns its summary and technical JSON from that single verification. No NFC needed.
     *
     * Blocks while gmrtd verifies, so call it off the main thread.
     *
     * @param aaChallenge the Active Authentication challenge the read used
     *   ([MrtdReadResult.aaChallenge]), if you have it. gmrtd then fails verification when the
     *   evidence doesn't match it, rather than accepting a response from any session. As on the
     *   read side, real relay-attack protection needs a challenge the verifying party issued.
     * @param trustedSource whether a reader you trust captured the CBOR: typically this app,
     *   with the CBOR stored where nothing else could have changed it. Anyone holding the
     *   capturing reader's ephemeral keys can reproduce Chip Authentication and PACE-CAM
     *   evidence, so it can't prove the chip was present. By default (`false`), the summary's
     *   [DocumentSummary.chipAuthenticity] therefore only reports Active Authentication bound to
     *   [aaChallenge]. Set `true` only for evidence from a trusted reader, never for CBOR
     *   received from elsewhere.
     * @param allowCompromisedKeys accepts documents signed with a key that is known to be
     *   compromised, as [MrtdReadOptions.allowCompromisedKeys] does for a read. Check
     *   [PassiveAuthSummary.compromisedKeyCheck] if you set it.
     * @throws DocumentJsonRegenerationException if verification fails.
     */
    @JvmStatic
    @JvmOverloads
    @WorkerThread
    @Throws(DocumentJsonRegenerationException::class)
    public fun regenerate(
        cbor: ByteArray,
        aaChallenge: ByteArray? = null,
        trustedSource: Boolean = false,
        allowCompromisedKeys: Boolean = false,
    ): RegeneratedDocument = GmrtdRuntime.serialized {
        val document = try {
            var verifier = Mobile.newVerifier()
            if (aaChallenge != null) verifier = verifier.withAAChallenge(aaChallenge)
            if (trustedSource) verifier = verifier.withTrustedSource()
            if (allowCompromisedKeys) verifier = verifier.withCompromisedKeysAllowed()
            verifier.verify(cbor)
        } catch (e: Exception) {
            throw DocumentJsonRegenerationException.VerificationFailed(e.message, e)
        }
        val technicalJson = try {
            document.documentExJson().decodeToString(throwOnInvalidSequence = true)
        } catch (e: CharacterCodingException) {
            throw DocumentJsonRegenerationException.InvalidUtf8(e)
        } catch (e: Exception) {
            throw DocumentJsonRegenerationException.VerificationFailed(e.message, e)
        }
        val summary = try {
            DocumentSummary.fromJson(document.summaryJson())
        } catch (e: IllegalArgumentException) {
            throw DocumentJsonRegenerationException.SummaryDecodingFailed(e.message, e)
        } catch (e: Exception) {
            throw DocumentJsonRegenerationException.VerificationFailed(e.message, e)
        }
        RegeneratedDocument(summary, technicalJson)
    }
}
