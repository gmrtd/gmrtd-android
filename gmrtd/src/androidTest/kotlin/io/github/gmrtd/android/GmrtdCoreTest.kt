package io.github.gmrtd.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The calls into the embedded gmrtd that don't need a chip. */
@RunWith(AndroidJUnit4::class)
class GmrtdCoreTest {
    private val validTd3 = MrtdReaderTest.VALID_TD3

    // If this fails after a bump, the AAR wasn't built from the release it claims to be.
    @Test
    fun coreVersionMatchesThePinnedRelease() {
        assertEquals(BuildConfig.GMRTD_CORE_VERSION, GmrtdVersionInfo.core)
    }

    @Test
    fun validatesMrzs() {
        val cases = mapOf(
            validTd3 to true,
            validTd3.replace("L898902C36", "L898902C37") to false,
            "not an mrz at all" to false,
        )
        for ((mrz, valid) in cases) {
            assertEquals(mrz, valid, isValidMrz(mrz))
        }
    }

    @Test
    fun locatesTd3AmongNoisyOcrLines() {
        val result = locateMrz(listOf("PASSPORT", validTd3.take(44), validTd3.drop(44), "noise"))

        assertEquals(validTd3, result.mrz)
        assertEquals(listOf(1, 2), result.matchedIndices)
    }

    @Test
    fun describesKnownOids() {
        assertTrue(oidDescription("2.23.136.1.1.1").isNotEmpty())
        assertEquals("", oidDescription("1.2.3.4.5.6.7.8.9"))
    }

    @Test
    fun sampleDocumentRegeneratesFromItsOwnCbor() {
        val cbor = SampleDocument.load().cbor!!

        val regenerated = DocumentJsonRegenerator.regenerate(cbor)

        assertTrue(regenerated.technicalJson.contains("nameOfHolder"))
        assertTrue(regenerated.technicalJson.contains("documentNumber"))
        assertNotNull(regenerated.summary.identityAttributes)
    }

    // Pins the model against the sample document's known values, so a change in gmrtd's summary
    // JSON fails here instead of silently dropping fields.
    @Test
    fun sampleDocumentSummaryDecodesItsKnownValues() {
        val summary = SampleDocument.load().summary

        // The sample's data groups come from different worked examples than its EF.SOD.
        assertFalse(summary.dataTrusted)
        assertEquals(ChipAuthStatus.None, summary.chipAuthenticity)
        val identity = summary.identityAttributes!!
        assertEquals("D23145890", identity.documentNumber)
        assertEquals("F", identity.sex)
        assertEquals("740812", identity.dateOfBirthMrzRaw)
        assertEquals("20120415", identity.dateOfExpiry)
        assertEquals(true, identity.expired)
        assertEquals("UTO", identity.nationality?.alpha3)
        assertTrue(identity.faceImages!!.first().data!!.isNotEmpty())
        assertTrue(identity.personsToNotify!!.isNotEmpty())
    }

    @Test
    fun sampleDocumentSummaryDecodesItsUnverifiedTrustChain() {
        val passiveAuth = SampleDocument.load().summary.passiveAuth!!

        assertEquals(PassiveAuthStatus.Failed, passiveAuth.status)
        assertNotNull(passiveAuth.error)
        assertEquals(null, passiveAuth.cardSecurity)
        val sod = passiveAuth.sod!!
        assertFalse(sod.verified)
        val signer = sod.chain!!.single()
        assertEquals(CertificateRole.DocumentSigner, signer.role)
        assertEquals("CN=DS-AUSTRIA-eMRTD, SERIALNUMBER=004015, OU=BMI, O=GV, C=AT", signer.subject)
        assertEquals("CN=CSCA-AUSTRIA, OU=BMI, O=GV, C=AT", signer.issuer)
        assertEquals("EC(BrainpoolP256r1)", signer.keyType)
        assertEquals(false, signer.ca)
        assertEquals(Instant.parse("2023-01-31T08:04:02Z"), signer.notBefore)
        assertEquals(Instant.parse("2033-05-06T08:04:02Z"), signer.notAfter)
    }

    // The sample has no Active Authentication evidence, so a challenge has nothing to mismatch.
    @Test
    fun regenerationAcceptsAnEightByteChallenge() {
        DocumentJsonRegenerator.regenerate(SampleDocument.load().cbor!!, aaChallenge = ByteArray(8) { 0x42 })
    }

    @Test
    fun regenerationRejectsAWrongLengthChallenge() {
        val cbor = SampleDocument.load().cbor!!

        assertThrows(DocumentJsonRegenerationException.VerificationFailed::class.java) {
            DocumentJsonRegenerator.regenerate(cbor, aaChallenge = byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun regenerationFromATrustedSource() {
        val regenerated = DocumentJsonRegenerator.regenerate(SampleDocument.load().cbor!!, trustedSource = true)

        assertEquals(ChipAuthStatus.None, regenerated.summary.chipAuthenticity)
        assertTrue(regenerated.technicalJson.contains("\"trustedSource\":true"))
    }

    @Test
    fun allowingCompromisedKeysDoesNotAcceptAnUnverifiedDocument() {
        val summary = DocumentJsonRegenerator.regenerate(SampleDocument.load().cbor!!, allowCompromisedKeys = true).summary

        assertFalse(summary.dataTrusted)
        // The sample's chain doesn't verify, so there is nothing to check.
        assertEquals(null, summary.passiveAuth!!.compromisedKeyCheck)
    }

    @Test
    fun regenerationRejectsGarbage() {
        assertThrows(DocumentJsonRegenerationException.VerificationFailed::class.java) {
            DocumentJsonRegenerator.regenerate(byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun messagesComeFromStringResources() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        assertEquals("Reading photo…", MrtdReadStatus.ReadingDataGroup(2).displayMessage(context))
        assertEquals("Reading data group 14…", MrtdReadStatus.ReadingDataGroup(14).displayMessage(context))
        assertEquals("Authenticating (PACE)…", MrtdReadStatus.Pace.displayMessage(context))
        assertEquals("Access denied. Check the MRZ or CAN.", MrtdReadException.AccessDenied(null, null).displayMessage(context))
        val errors = listOf(
            MrtdReadException.NfcNotSupported(),
            MrtdReadException.NfcDisabled(),
            MrtdReadException.InvalidCredential(null, null),
            MrtdReadException.InvalidAAChallenge(),
            MrtdReadException.UnsupportedTag(),
            MrtdReadException.Interrupted(null, null),
            MrtdReadException.CredentialNotUsable(null, null),
            MrtdReadException.NotAuthentic(null, null, null),
            MrtdReadException.ReadFailed(null, null),
            MrtdReadException.SummaryDecodingFailed(null, null),
        )
        for (error in errors) {
            assertTrue(error.toString(), error.displayMessage(context).isNotBlank())
        }
    }
}
