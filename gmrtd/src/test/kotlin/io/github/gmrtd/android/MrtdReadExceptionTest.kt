package io.github.gmrtd.android

import io.github.gmrtd.mobile.Mobile
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MrtdReadExceptionTest {
    private val gmrtdError = Exception("[ReadDocument] runSteps error: [runSteps] error: [performBac] BAC failed")

    // gmrtd's mobile.READ_ERROR_* values are a fixed contract, pinned by its TestReadErrorValues.
    @Test
    fun readErrorCodesMatchGmrtdsContract() {
        assertEquals(0L, Mobile.READ_ERROR_NONE)
        assertEquals(1L, Mobile.READ_ERROR_OTHER)
        assertEquals(2L, Mobile.READ_ERROR_ACCESS_CONTROL_FAILED)
        assertEquals(3L, Mobile.READ_ERROR_NO_SECURE_MESSAGING)
        assertEquals(4L, Mobile.READ_ERROR_DOCUMENT_NOT_AUTHENTIC)
    }

    @Test
    fun readErrorsAreClassifiedFromGmrtdsLastReadError() {
        val cases = mapOf(
            Mobile.READ_ERROR_ACCESS_CONTROL_FAILED to MrtdReadException.AccessDenied::class,
            Mobile.READ_ERROR_NO_SECURE_MESSAGING to MrtdReadException.CredentialNotUsable::class,
            Mobile.READ_ERROR_DOCUMENT_NOT_AUTHENTIC to MrtdReadException.NotAuthentic::class,
            Mobile.READ_ERROR_OTHER to MrtdReadException.ReadFailed::class,
            Mobile.READ_ERROR_NONE to MrtdReadException.ReadFailed::class,
            99L to MrtdReadException.ReadFailed::class,
        )
        for ((readError, expected) in cases) {
            val classified = classifyReadError(gmrtdError, readError, connectionFailure = null)
            assertEquals("$readError", expected, classified::class)
            assertEquals(gmrtdError.message, classified.message)
            assertSame(gmrtdError, classified.cause)
        }
    }

    @Test
    fun aConnectionFailureTakesPrecedenceOverGmrtdsClassification() {
        val tagLost = IOException("Tag was lost.")
        for (readError in listOf(Mobile.READ_ERROR_ACCESS_CONTROL_FAILED, Mobile.READ_ERROR_DOCUMENT_NOT_AUTHENTIC, Mobile.READ_ERROR_OTHER)) {
            val classified = classifyReadError(gmrtdError, readError, tagLost)
            assertTrue("$readError", classified is MrtdReadException.Interrupted)
            assertSame(tagLost, classified.cause)
            assertTrue(classified.suppressed.contains(gmrtdError))
        }
    }

    @Test
    fun notAuthenticCarriesTheRejectedSummary() {
        val rejectedJson = """{"dataTrusted":false,"chipAuthenticity":0,"passiveAuth":{"status":"FAILED","error":"PA failed","sod":{"verified":false}}}"""

        val error = MrtdReadException.NotAuthentic("not authentic", null, gmrtdError)
            .withRejectedSummary { rejectedJson.toByteArray() }

        assertEquals("not authentic", error.message)
        assertSame(gmrtdError, error.cause)
        val summary = error.summary!!
        assertEquals(false, summary.dataTrusted)
        assertEquals(PassiveAuthStatus.Failed, summary.passiveAuth!!.status)
        assertEquals(false, summary.passiveAuth.sod!!.verified)
    }

    @Test
    fun notAuthenticWithoutAUsableSummaryHasNone() {
        val base = MrtdReadException.NotAuthentic("not authentic", null, gmrtdError)
        val sources = listOf<() -> ByteArray?>(
            { null },
            { throw Exception("no document") },
            { "not json".toByteArray() },
        )
        for (source in sources) {
            assertNull(base.withRejectedSummary(source).summary)
        }
    }
}
