package io.github.gmrtd.android

import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DocumentSummaryTest {
    private fun decode(json: String) = DocumentSummary.fromJson(json.toByteArray())

    private fun passiveAuth(json: String) =
        decode("""{"dataTrusted":true,"chipAuthenticity":0,"passiveAuth":$json}""").passiveAuth

    private fun identity(json: String) =
        decode("""{"dataTrusted":true,"chipAuthenticity":0,"identityAttributes":$json}""").identityAttributes

    @Test
    fun passiveAuthSummaryDecodesItsTrustChains() {
        val verified = passiveAuth(
            """
            {"status":"VERIFIED","sod":{"verified":true,"chain":[
              {"role":"DOCUMENT_SIGNER","expired":true,"notAfter":"2022-12-01T01:25:53Z","fingerprintSha256":"AB","ca":false},
              {"role":"CSCA_LINK","notBefore":"2016-09-09T00:00:00.5Z","fingerprintSha256":"CD","ca":true},
              {"role":"FUTURE_ROLE","fingerprintSha256":"EF","ca":true}]},
             "cardSecurity":{"verified":false}}
            """,
        )!!

        assertEquals(PassiveAuthStatus.Verified, verified.status)
        val chain = verified.sod!!.chain!!
        assertEquals(
            listOf(CertificateRole.DocumentSigner, CertificateRole.CscaLink, CertificateRole.Other("FUTURE_ROLE")),
            chain.map { it.role },
        )
        assertEquals(true, chain[0].expired)
        assertEquals(Instant.parse("2022-12-01T01:25:53Z"), chain[0].notAfter)
        assertEquals(Instant.parse("2016-09-09T00:00:00.500Z"), chain[1].notBefore)
        assertNull(chain[2].expired)
        assertEquals(false, verified.cardSecurity!!.verified)
        assertNull(verified.cardSecurity.chain)
    }

    @Test
    fun passiveAuthStatusDecodesKnownAndUnknownValues() {
        val cases = mapOf(
            "VERIFIED" to PassiveAuthStatus.Verified,
            "FAILED" to PassiveAuthStatus.Failed,
            "NOT_PERFORMED" to PassiveAuthStatus.NotPerformed,
            "SOMETHING_NEW" to PassiveAuthStatus.Other("SOMETHING_NEW"),
        )
        for ((raw, expected) in cases) {
            assertEquals(raw, expected, passiveAuth("""{"status":"$raw"}""")!!.status)
        }
    }

    @Test
    fun summaryWithoutPassiveAuthDecodes() {
        // Summaries from gmrtd releases before 1.4.0 have no passiveAuth.
        assertNull(decode("""{"dataTrusted":false,"chipAuthenticity":0}""").passiveAuth)
    }

    @Test
    fun invalidCertificateDateFailsTheDecode() {
        assertThrows(IllegalArgumentException::class.java) {
            passiveAuth("""{"status":"VERIFIED","sod":{"verified":true,"chain":[{"role":"CSCA","notAfter":"not a date"}]}}""")
        }
    }

    @Test
    fun missingRequiredFieldFailsTheDecode() {
        assertThrows(IllegalArgumentException::class.java) { decode("""{"chipAuthenticity":0}""") }
    }

    @Test
    fun unknownKeysAreIgnored() {
        val summary = decode("""{"dataTrusted":true,"chipAuthenticity":0,"somethingNew":{"x":[1,2]}}""")
        assertEquals(true, summary.dataTrusted)
    }

    @Test
    fun chipAuthenticityDecodesKnownAndUnknownValues() {
        val cases = mapOf(
            0 to ChipAuthStatus.None,
            1 to ChipAuthStatus.PaceCam,
            2 to ChipAuthStatus.ChipAuthentication,
            3 to ChipAuthStatus.ActiveAuthentication,
            7 to ChipAuthStatus.Other(7),
        )
        for ((value, expected) in cases) {
            assertEquals("$value", expected, decode("""{"dataTrusted":true,"chipAuthenticity":$value}""").chipAuthenticity)
        }
    }

    // `expired` is omitempty on the Go side (absent when expiry can't be determined).
    @Test
    fun expiredDecodesWhenPresentOrAbsent() {
        assertEquals(true, identity("""{"dateOfExpiry":"20120415","expired":true}""")!!.expired)
        assertEquals(false, identity("""{"dateOfExpiry":"20990101","expired":false}""")!!.expired)
        assertNull(identity("""{"dateOfExpiryMrzRaw":"999999"}""")!!.expired)
    }

    // `dateOfBirthSource` is omitempty on the Go side, and absent before gmrtd 1.6.0.
    @Test
    fun dateOfBirthSourceDecodesAllShapes() {
        val singapore = identity("""{"dateOfBirth":"19640812","dateOfBirthSource":"DG1_MRZ_SG_NRIC","dateOfBirthMrzRaw":"640812","age":62}""")!!
        assertEquals(DateOfBirthSource.Dg1MrzSgNric, singapore.dateOfBirthSource)
        assertEquals("19640812", singapore.dateOfBirth)
        assertEquals("640812", singapore.dateOfBirthMrzRaw)
        assertEquals(62, singapore.age)

        val cases = mapOf(
            "DG11" to DateOfBirthSource.Dg11,
            "DG1_MRZ" to DateOfBirthSource.Dg1Mrz,
            "SOMETHING_NEW" to DateOfBirthSource.Other("SOMETHING_NEW"),
        )
        for ((raw, expected) in cases) {
            assertEquals(raw, expected, identity("""{"dateOfBirthSource":"$raw"}""")!!.dateOfBirthSource)
        }
        assertNull(identity("""{"dateOfBirth":"740812"}""")!!.dateOfBirthSource)
    }

    @Test
    fun imagesDecodeFromBase64WithTheirFormat() {
        val images = identity(
            """{"faceImages":[{"data":"/9j/4A==","format":"image/jpeg"},{"data":"AAAADA==","format":"image/jp2"},{"format":"image/png"}]}""",
        )!!.faceImages!!

        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()), images[0].data)
        assertEquals(ImageFormat.Jpeg, images[0].format)
        assertEquals(ImageFormat.Jpeg2000, images[1].format)
        assertEquals(ImageFormat.Other("image/png"), images[2].format)
        assertNull(images[2].data)
    }

    @Test
    fun imageDataCantBeChangedThroughItsBytes() {
        val image = identity("""{"faceImages":[{"data":"AQID","format":"image/jpeg"}]}""")!!.faceImages!!.single()

        image.data!![0] = 9

        assertArrayEquals(byteArrayOf(1, 2, 3), image.data)
    }

    @Test
    fun invalidBase64FailsTheDecode() {
        assertThrows(IllegalArgumentException::class.java) { identity("""{"faceImages":[{"data":"not base64!"}]}""") }
    }

    @Test
    fun summariesCompareByValue() {
        val json = """{"dataTrusted":true,"chipAuthenticity":3,"identityAttributes":{"documentNumber":"L898902C3","faceImages":[{"data":"AQID"}]}}"""
        assertEquals(decode(json), decode(json))
        assertFalse(decode(json) == decode(json.replace("L898902C3", "L898902C4")))
        assertNotNull(decode(json).identityAttributes)
    }
}
