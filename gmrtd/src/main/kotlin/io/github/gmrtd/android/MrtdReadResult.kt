package io.github.gmrtd.android

/** The result of a successful read. */
public class MrtdReadResult internal constructor(
    cbor: ByteArray?,
    /** The document's trust state and identity data. */
    public val summary: DocumentSummary,
    aaChallenge: ByteArray?,
) {
    private val cborBytes = cbor
    private val aaChallengeBytes = aaChallenge

    /**
     * The read as CBOR: a self-contained, verifiable snapshot of the document and its session.
     * Persist it to re-verify the document later with [DocumentJsonRegenerator.regenerate], here
     * or on a server with gmrtd's verifier. `null` if gmrtd couldn't serialise the read.
     */
    public val cbor: ByteArray? get() = cborBytes?.copyOf()

    /**
     * The Active Authentication challenge this read was bound to: [MrtdReadOptions.aaChallenge],
     * or the one generated on the device. Store it with [cbor] and pass it back to
     * [DocumentJsonRegenerator.regenerate], so re-verification checks the same challenge.
     */
    public val aaChallenge: ByteArray? get() = aaChallengeBytes?.copyOf()
}
