package io.github.gmrtd.android

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

/** Decodes gmrtd's JSON. Unknown keys are ignored, so summaries from newer gmrtd releases still decode. */
internal val GmrtdJson: Json = Json { ignoreUnknownKeys = true }

/** A Go `time.Time`: RFC 3339, with or without fractional seconds. */
internal object Rfc3339InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("io.github.gmrtd.android.Rfc3339Instant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val raw = decoder.decodeString()
        return try {
            OffsetDateTime.parse(raw).toInstant()
        } catch (e: DateTimeParseException) {
            throw SerializationException("invalid RFC 3339 date: $raw", e)
        }
    }

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(value.toString())
    }
}

/** A Go `[]byte`, which encoding/json writes as standard Base64. */
internal object Base64ByteArraySerializer : KSerializer<ByteArray> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("io.github.gmrtd.android.Base64Bytes", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ByteArray = try {
        Base64.getDecoder().decode(decoder.decodeString())
    } catch (e: IllegalArgumentException) {
        throw SerializationException("invalid Base64", e)
    }

    override fun serialize(encoder: Encoder, value: ByteArray) {
        encoder.encodeString(Base64.getEncoder().encodeToString(value))
    }
}

/** A Go string enum, decoded to one of [known] or, for a value this library doesn't know yet, to [other]. */
internal abstract class OpenStringEnumSerializer<T : Any>(
    name: String,
    private val known: () -> List<T>,
    private val raw: (T) -> String,
    private val other: (String) -> T,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("io.github.gmrtd.android.$name", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): T {
        val value = decoder.decodeString()
        return known().firstOrNull { raw(it) == value } ?: other(value)
    }

    override fun serialize(encoder: Encoder, value: T) {
        encoder.encodeString(raw(value))
    }
}

internal object PassiveAuthStatusSerializer : OpenStringEnumSerializer<PassiveAuthStatus>(
    "PassiveAuthStatus",
    { listOf(PassiveAuthStatus.Verified, PassiveAuthStatus.Failed, PassiveAuthStatus.NotPerformed) },
    { it.raw },
    PassiveAuthStatus::Other,
)

internal object CompromisedKeyStatusSerializer : OpenStringEnumSerializer<CompromisedKeyStatus>(
    "CompromisedKeyStatus",
    {
        listOf(
            CompromisedKeyStatus.NotListed,
            CompromisedKeyStatus.PossibleMatch,
            CompromisedKeyStatus.Compromised,
        )
    },
    { it.raw },
    CompromisedKeyStatus::Other,
)

internal object CompromisedKeyMatchedBySerializer : OpenStringEnumSerializer<CompromisedKeyMatchedBy>(
    "CompromisedKeyMatchedBy",
    {
        listOf(
            CompromisedKeyMatchedBy.PublicKey,
            CompromisedKeyMatchedBy.IssuerAndSerial,
            CompromisedKeyMatchedBy.CountryAndSerial,
            CompromisedKeyMatchedBy.ClosePrimes,
        )
    },
    { it.raw },
    CompromisedKeyMatchedBy::Other,
)

internal object CertificateRoleSerializer : OpenStringEnumSerializer<CertificateRole>(
    "CertificateRole",
    { listOf(CertificateRole.DocumentSigner, CertificateRole.Csca, CertificateRole.CscaLink) },
    { it.raw },
    CertificateRole::Other,
)

internal object DateOfBirthSourceSerializer : OpenStringEnumSerializer<DateOfBirthSource>(
    "DateOfBirthSource",
    { listOf(DateOfBirthSource.Dg11, DateOfBirthSource.Dg1Mrz, DateOfBirthSource.Dg1MrzSgNric) },
    { it.raw },
    DateOfBirthSource::Other,
)

internal object ImageFormatSerializer : OpenStringEnumSerializer<ImageFormat>(
    "ImageFormat",
    { listOf(ImageFormat.Jpeg, ImageFormat.Jpeg2000) },
    { it.raw },
    ImageFormat::Other,
)

internal object ChipAuthStatusSerializer : KSerializer<ChipAuthStatus> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("io.github.gmrtd.android.ChipAuthStatus", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): ChipAuthStatus = when (val value = decoder.decodeInt()) {
        ChipAuthStatus.None.value -> ChipAuthStatus.None
        ChipAuthStatus.PaceCam.value -> ChipAuthStatus.PaceCam
        ChipAuthStatus.ChipAuthentication.value -> ChipAuthStatus.ChipAuthentication
        ChipAuthStatus.ActiveAuthentication.value -> ChipAuthStatus.ActiveAuthentication
        else -> ChipAuthStatus.Other(value)
    }

    override fun serialize(encoder: Encoder, value: ChipAuthStatus) {
        encoder.encodeInt(value.value)
    }
}
