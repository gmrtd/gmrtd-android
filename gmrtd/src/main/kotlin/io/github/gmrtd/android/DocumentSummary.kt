@file:UseSerializers(Rfc3339InstantSerializer::class)

package io.github.gmrtd.android

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

// These types mirror gmrtd's document.DocumentSummary JSON (document/document_summary.go,
// document/passive_auth_summary.go) field for field, and must be kept in step with it by hand,
// as GmrtdKit's DocumentSummary.swift is. gomobile can't bind nested structs or slices, which is
// why the summary crosses the binding as JSON. Every optional field defaults to null because Go
// leaves empty fields out.

/** A document's trust state and identity data, decoded from gmrtd's `SummaryJson()`. */
@Serializable
@ConsistentCopyVisibility
public data class DocumentSummary internal constructor(
    /** Whether Passive Authentication verified the document's data. */
    public val dataTrusted: Boolean,
    public val chipAuthenticity: ChipAuthStatus,
    public val ldsVersion: String? = null,
    public val unicodeVersion: String? = null,
    /**
     * The data groups' contents, whether or not [dataTrusted]: a document that failed Passive
     * Authentication still shows its (unverified) data, e.g. for manual review. [dataTrusted] is
     * the only signal that it was cryptographically verified.
     */
    public val identityAttributes: IdentityAttributes? = null,
    /** The Passive Authentication outcome and certificate chains behind [dataTrusted], for display. */
    public val passiveAuth: PassiveAuthSummary? = null,
) {
    public companion object {
        /**
         * Decodes gmrtd's `SummaryJson()` output.
         *
         * @throws IllegalArgumentException if [json] isn't a valid summary.
         */
        @JvmStatic
        public fun fromJson(json: ByteArray): DocumentSummary = GmrtdJson.decodeFromString(serializer(), json.decodeToString())
    }
}

/** The Passive Authentication outcome and certificate trust chains (gmrtd's `document.PassiveAuthSummary`). */
@Serializable
@ConsistentCopyVisibility
public data class PassiveAuthSummary internal constructor(
    public val status: PassiveAuthStatus,
    public val error: String? = null,
    public val sod: SignedObjectTrust? = null,
    /** `null` when the document has no EF.CardSecurity. */
    public val cardSecurity: SignedObjectTrust? = null,
    /**
     * Whether the document was signed with a key that is known to be compromised, in which case
     * anyone may have signed it, even if [sod] is verified. `null` when no certificate chain
     * verified, or for summaries from gmrtd releases before 1.16.0.
     */
    public val compromisedKeyCheck: CompromisedKeyCheck? = null,
)

/**
 * The outcome of checking the verified certificate chains for compromised keys (gmrtd's
 * `compromisedkeys.Result`).
 *
 * A flagged document is not necessarily forged: its holder may have a genuine one, and should be
 * offered another form of verification.
 */
@Serializable
@ConsistentCopyVisibility
public data class CompromisedKeyCheck internal constructor(
    public val status: CompromisedKeyStatus,
    /** The date of gmrtd's list (YYYY-MM-DD). Later compromises are not in it. */
    public val listUpdated: String? = null,
    public val matches: List<CompromisedKeyMatch>? = null,
)

/** gmrtd's `compromisedkeys.Status`. */
@Serializable(with = CompromisedKeyStatusSerializer::class)
public sealed class CompromisedKeyStatus {
    /** The value in gmrtd's JSON, e.g. `NOT_LISTED`. */
    public abstract val raw: String

    /** Nothing matched. This doesn't mean that a certificate hasn't been revoked. */
    public data object NotListed : CompromisedKeyStatus() {
        override val raw: String get() = "NOT_LISTED"
    }

    /** Only the country and serial number match an entry, which can be a coincidence. */
    public data object PossibleMatch : CompromisedKeyStatus() {
        override val raw: String get() = "POSSIBLE_MATCH"
    }

    public data object Compromised : CompromisedKeyStatus() {
        override val raw: String get() = "COMPROMISED"
    }

    /** A value from a newer gmrtd than this library knows about. */
    public data class Other(override val raw: String) : CompromisedKeyStatus()
}

/** What identified a certificate in a [CompromisedKeyMatch] (gmrtd's `compromisedkeys.MatchedBy`). */
@Serializable(with = CompromisedKeyMatchedBySerializer::class)
public sealed class CompromisedKeyMatchedBy {
    /** The value in gmrtd's JSON, e.g. `publicKey`. */
    public abstract val raw: String

    public data object PublicKey : CompromisedKeyMatchedBy() {
        override val raw: String get() = "publicKey"
    }

    public data object IssuerAndSerial : CompromisedKeyMatchedBy() {
        override val raw: String get() = "issuerAndSerial"
    }

    public data object CountryAndSerial : CompromisedKeyMatchedBy() {
        override val raw: String get() = "countryAndSerial"
    }

    /** Not listed, but the RSA key's primes are so close that anyone can calculate its private key. */
    public data object ClosePrimes : CompromisedKeyMatchedBy() {
        override val raw: String get() = "closePrimes"
    }

    /** A value from a newer gmrtd than this library knows about. */
    public data class Other(override val raw: String) : CompromisedKeyMatchedBy()
}

/** A certificate that matched (gmrtd's `compromisedkeys.Match`). */
@Serializable
@ConsistentCopyVisibility
public data class CompromisedKeyMatch internal constructor(
    public val status: CompromisedKeyStatus,
    public val matchedBy: CompromisedKeyMatchedBy,
    /** The same value as [TrustChainCertificate.fingerprintSha256]. */
    public val fingerprintSha256: String? = null,
    /** `null` for [CompromisedKeyMatchedBy.ClosePrimes]. */
    public val entry: CompromisedKeyEntry? = null,
)

/**
 * An entry in gmrtd's list of compromised keys, with the source of the claim and how gmrtd verified
 * it (gmrtd's `compromisedkeys.Entry`, without the encoded issuer name it uses for matching). Dates
 * are YYYY-MM-DD; the serial number and hashes are hex.
 */
@Serializable
@ConsistentCopyVisibility
public data class CompromisedKeyEntry internal constructor(
    /** Alpha-2 code. */
    public val country: String? = null,
    public val issuer: String? = null,
    public val serialNumber: String? = null,
    public val publicKeySha256: String? = null,
    public val certificateSha256: String? = null,
    public val notBefore: String? = null,
    public val notAfter: String? = null,
    public val reason: String? = null,
    /** The reason in words (English). */
    public val summary: String? = null,
    public val sources: List<CompromisedKeySource>? = null,
    public val verification: List<CompromisedKeyVerification>? = null,
    public val added: String? = null,
)

/** Where the claim that a key is compromised came from (gmrtd's `compromisedkeys.Source`). */
@Serializable
@ConsistentCopyVisibility
public data class CompromisedKeySource internal constructor(
    public val type: String? = null,
    public val name: String? = null,
    public val url: String? = null,
    public val published: String? = null,
    public val retrieved: String? = null,
)

/** A check gmrtd made before listing a key (gmrtd's `compromisedkeys.Verification`). */
@Serializable
@ConsistentCopyVisibility
public data class CompromisedKeyVerification internal constructor(
    public val check: String? = null,
    public val result: String? = null,
    public val detail: String? = null,
    public val date: String? = null,
)

@Serializable(with = PassiveAuthStatusSerializer::class)
public sealed class PassiveAuthStatus {
    /** The value in gmrtd's JSON, e.g. `VERIFIED`. */
    public abstract val raw: String

    public data object Verified : PassiveAuthStatus() {
        override val raw: String get() = "VERIFIED"
    }

    public data object Failed : PassiveAuthStatus() {
        override val raw: String get() = "FAILED"
    }

    public data object NotPerformed : PassiveAuthStatus() {
        override val raw: String get() = "NOT_PERFORMED"
    }

    /** A status from a newer gmrtd than this library knows about. */
    public data class Other(override val raw: String) : PassiveAuthStatus()
}

/**
 * The trust chain of one signed object, EF.SOD or EF.CardSecurity (gmrtd's
 * `document.SignedObjectTrust`).
 *
 * When [verified], [chain] is the verified chain: each document signer certificate followed by
 * the trusted CSCA (or CSCA link) certificate that issued it. Otherwise [chain] only holds the
 * document signer certificates embedded in the document, if they can be identified. Those are
 * chip-supplied and **unverified**: show them as "claims to be signed by", never as trusted.
 */
@Serializable
@ConsistentCopyVisibility
public data class SignedObjectTrust internal constructor(
    public val verified: Boolean,
    public val chain: List<TrustChainCertificate>? = null,
)

@Serializable(with = CertificateRoleSerializer::class)
public sealed class CertificateRole {
    /** The value in gmrtd's JSON, e.g. `DOCUMENT_SIGNER`. */
    public abstract val raw: String

    public data object DocumentSigner : CertificateRole() {
        override val raw: String get() = "DOCUMENT_SIGNER"
    }

    public data object Csca : CertificateRole() {
        override val raw: String get() = "CSCA"
    }

    public data object CscaLink : CertificateRole() {
        override val raw: String get() = "CSCA_LINK"
    }

    /** A role from a newer gmrtd than this library knows about. */
    public data class Other(override val raw: String) : CertificateRole()
}

/**
 * One certificate in a trust chain, for display (gmrtd's `document.TrustChainCertificate` and
 * `cms.CertificateInfo`). Fields gmrtd couldn't read from a malformed certificate are `null`.
 */
@Serializable
@ConsistentCopyVisibility
public data class TrustChainCertificate internal constructor(
    public val role: CertificateRole,
    /**
     * Whether the certificate had expired when the summary was built. Informational only:
     * verification is at the time of signing, so expired certificates are normal for older
     * documents. `null` when the validity period can't be read.
     */
    public val expired: Boolean? = null,
    public val subject: String? = null,
    public val issuer: String? = null,
    /** The subject's countryName as encoded in the certificate; case varies by issuer. */
    public val country: String? = null,
    /** Hex. */
    public val serialNumber: String? = null,
    public val notBefore: Instant? = null,
    public val notAfter: Instant? = null,
    /** E.g. `EC(BrainpoolP256r1)` or `RSA(3072)`. */
    public val keyType: String? = null,
    public val signatureAlgorithm: String? = null,
    /** Hex. */
    public val subjectKeyId: String? = null,
    /** Hex. */
    public val authorityKeyId: String? = null,
    /** Hex SHA-256 of the DER certificate. */
    public val fingerprintSha256: String? = null,
    public val ca: Boolean? = null,
)

/** gmrtd's `document.ChipAuthStatus`: which chip authentication, if any, verifiably succeeded. */
@Serializable(with = ChipAuthStatusSerializer::class)
public sealed class ChipAuthStatus {
    /** The value in gmrtd's JSON. */
    public abstract val value: Int

    public data object None : ChipAuthStatus() {
        override val value: Int get() = 0
    }

    public data object PaceCam : ChipAuthStatus() {
        override val value: Int get() = 1
    }

    public data object ChipAuthentication : ChipAuthStatus() {
        override val value: Int get() = 2
    }

    public data object ActiveAuthentication : ChipAuthStatus() {
        override val value: Int get() = 3
    }

    /** A status from a newer gmrtd than this library knows about. */
    public data class Other(override val value: Int) : ChipAuthStatus()
}

/** An MRZ alpha-3 country code resolved to its alpha-2 code and name (gmrtd's `document.CountryInfo`). */
@Serializable
@ConsistentCopyVisibility
public data class CountryInfo internal constructor(
    public val alpha3: String? = null,
    public val alpha2: String? = null,
    public val name: String? = null,
)

/** gmrtd's `mrz.MrzName`. */
@Serializable
@ConsistentCopyVisibility
public data class MrzName internal constructor(
    public val primary: String? = null,
    public val secondary: String? = null,
)

/** An image, such as the face photo or signature, with its detected format (gmrtd's `document.ImageData`). */
@Serializable
public class ImageData internal constructor(
    @SerialName("data")
    @Serializable(with = Base64ByteArraySerializer::class)
    private val bytes: ByteArray? = null,
    public val format: ImageFormat? = null,
) {
    /**
     * The image as stored on the chip (a copy). Android has no built-in JPEG 2000 decoder, so a
     * [ImageFormat.Jpeg2000] image needs a decoder library to display.
     */
    public val data: ByteArray? get() = bytes?.copyOf()

    override fun equals(other: Any?): Boolean =
        other is ImageData && bytes.contentEquals(other.bytes) && format == other.format

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + format.hashCode()

    override fun toString(): String = "ImageData(format=$format, size=${bytes?.size})"
}

/** gmrtd's `utils.ImageFormat`. */
@Serializable(with = ImageFormatSerializer::class)
public sealed class ImageFormat {
    /** The MIME type in gmrtd's JSON, e.g. `image/jpeg`. */
    public abstract val raw: String

    public data object Jpeg : ImageFormat() {
        override val raw: String get() = "image/jpeg"
    }

    public data object Jpeg2000 : ImageFormat() {
        override val raw: String get() = "image/jp2"
    }

    /** A format this library doesn't know, or one gmrtd couldn't detect. */
    public data class Other(override val raw: String) : ImageFormat()
}

/** Where [IdentityAttributes.dateOfBirth] came from (gmrtd's `document.DateOfBirthSource`). */
@Serializable(with = DateOfBirthSourceSerializer::class)
public sealed class DateOfBirthSource {
    /** The value in gmrtd's JSON, e.g. `DG11`. */
    public abstract val raw: String

    /** DG11's full date of birth (YYYYMMDD). */
    public data object Dg11 : DateOfBirthSource() {
        override val raw: String get() = "DG11"
    }

    /** The DG1 MRZ, raw YYMMDD (no century). */
    public data object Dg1Mrz : DateOfBirthSource() {
        override val raw: String get() = "DG1_MRZ"
    }

    /**
     * The DG1 MRZ's YYMMDD, expanded to YYYYMMDD with the century encoded by the Singapore NRIC
     * in the MRZ optional data ('S' = 19xx, 'T' = 20xx).
     */
    public data object Dg1MrzSgNric : DateOfBirthSource() {
        override val raw: String get() = "DG1_MRZ_SG_NRIC"
    }

    /** A source from a newer gmrtd than this library knows about. */
    public data class Other(override val raw: String) : DateOfBirthSource()
}

/** gmrtd's `document.PersonToNotify` (DG16). */
@Serializable
@ConsistentCopyVisibility
public data class PersonToNotify internal constructor(
    public val dateRecorded: String? = null,
    public val name: MrzName? = null,
    public val telephone: String? = null,
    public val address: List<String>? = null,
)

/**
 * The data spread across the document's data groups (the DG1 MRZ, DG2, DG7, DG11, DG12 and
 * DG16), flattened. Where several data groups carry the same field, the more detailed one wins;
 * see gmrtd's `buildIdentityAttributes`.
 */
@Serializable
@ConsistentCopyVisibility
public data class IdentityAttributes internal constructor(
    public val documentCode: String? = null,
    public val issuingState: CountryInfo? = null,
    public val documentNumber: String? = null,
    public val nationality: CountryInfo? = null,
    public val sex: String? = null,
    /** From DG11 if present, else the DG1 MRZ. [nameMrzRaw] is always the DG1 MRZ value. */
    public val name: MrzName? = null,
    public val nameMrzRaw: MrzName? = null,
    public val otherNames: List<MrzName>? = null,
    /**
     * DG11's full date of birth (YYYYMMDD) if present, else the DG1 MRZ value: raw YYMMDD (no
     * century), except where the issuer's own MRZ data gives the century (currently Singapore,
     * from the NRIC), when it is YYYYMMDD. [dateOfBirthSource] says which applies.
     */
    public val dateOfBirth: String? = null,
    /** Where [dateOfBirth] came from. `null` when there's no [dateOfBirth]. */
    public val dateOfBirthSource: DateOfBirthSource? = null,
    public val dateOfBirthMrzRaw: String? = null,
    public val dateOfBirthDg11Raw: String? = null,
    /** Set only when [dateOfBirth] has an explicit century; see [possibleAges] otherwise. */
    public val age: Int? = null,
    /**
     * Candidate ages, youngest first, when [dateOfBirth]'s century is ambiguous (a 6-digit
     * YYMMDD from the DG1 MRZ only). Empty or `null` whenever [age] is set.
     */
    public val possibleAges: List<Int>? = null,
    public val dateOfExpiry: String? = null,
    public val dateOfExpiryMrzRaw: String? = null,
    /**
     * Whether [dateOfExpiry] is before today in the device's time zone (a document is valid
     * through its expiry date). `null` when it can't be determined, e.g. no DG1, or an expiry that
     * isn't a real date such as "999999". Not a factor in [DocumentSummary.dataTrusted]: an
     * expired document is still authentic, and whether expiry matters is your app's policy.
     */
    public val expired: Boolean? = null,
    public val placeOfBirth: List<String>? = null,
    public val address: List<String>? = null,
    public val telephone: String? = null,
    public val profession: String? = null,
    public val title: String? = null,
    /** DG11 only. */
    public val personalNumber: String? = null,
    /** Raw MRZ, unresolved. */
    public val mrzOptionalData: String? = null,
    /** TD1 only. */
    public val mrzOptionalData2: String? = null,
    public val issuingAuthority: String? = null,
    public val dateOfIssue: String? = null,
    public val dateOfIssueRaw: String? = null,
    public val faceImages: List<ImageData>? = null,
    public val signatureImages: List<ImageData>? = null,
    public val documentImageFront: ImageData? = null,
    public val documentImageRear: ImageData? = null,
    public val personsToNotify: List<PersonToNotify>? = null,
)
