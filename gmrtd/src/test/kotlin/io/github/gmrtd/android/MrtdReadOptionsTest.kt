package io.github.gmrtd.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MrtdReadOptionsTest {
    @Test
    fun everythingIsOffByDefault() {
        val options = MrtdReadOptions()

        assertEquals(
            listOf(false, false, false, false, false, false),
            listOf(
                options.skipPace,
                options.allowBacFallbackOnPaceError,
                options.requireAuthenticDocument,
                options.skipImages,
                options.extendedLength,
                options.allowCompromisedKeys,
            ),
        )
        assertNull(options.aaChallenge)
    }

    @Test
    fun aaChallengeCantBeChangedAfterTheFact() {
        val challenge = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val options = MrtdReadOptions(aaChallenge = challenge)

        challenge[0] = 9
        options.aaChallenge!![1] = 9

        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8), options.aaChallenge)
    }

    @Test
    fun credentialsKeepTheirValuesOutOfToString() {
        val credentials = listOf(
            MrtdCredential.Mrz("P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<L898902C36UTO7408122F1204159ZE184226B<<<<<10"),
            MrtdCredential.Can("123456"),
            MrtdCredential.Mrzi("L898902C3", "740812", "120415"),
        )
        for (credential in credentials) {
            val text = credential.toString()
            for (secret in listOf("ERIKSSON", "123456", "L898902C3", "740812", "120415")) {
                assertFalse(text, text.contains(secret))
            }
        }
    }
}
