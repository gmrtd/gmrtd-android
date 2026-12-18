package io.github.gmrtd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The search logic only; MrzTest (androidTest) checks it with gmrtd's real validation.
class MrzLocatorTest {
    private val td3 = listOf(
        "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<",
        "L898902C36UTO7408122F1204159ZE184226B<<<<<10",
    )
    private val td1 = listOf(
        "I<UTOD231458907<<<<<<<<<<<<<<<",
        "7408122F1204159UTO<<<<<<<<<<<6",
        "ERIKSSON<<ANNA<MARIA<<<<<<<<<<",
    )
    private val valid = setOf(td3.joinToString(""), td1.joinToString(""))

    private fun locate(lines: List<String>) = locateMrz(lines) { it in valid }

    @Test
    fun findsTd3AmongNoisyLines() {
        val result = locate(listOf("PASSPORT", "some ocr noise line") + td3 + "trailing noise")

        assertEquals(td3.joinToString(""), result.mrz)
        assertEquals(listOf(2, 3), result.matchedIndices)
        assertEquals(listOf(2, 3), result.potentialIndices)
    }

    @Test
    fun findsNothingWithoutAValidMrz() {
        val result = locate(listOf("not an mrz", "still not an mrz"))

        assertNull(result.mrz)
        assertEquals(emptyList<Int>(), result.matchedIndices)
        assertEquals(0, result.candidatesTried)
    }

    @Test
    fun needsEveryLineOfTheFormat() {
        val result = locate(listOf(td3[0], "too short"))

        assertNull(result.mrz)
        assertEquals(listOf(0), result.potentialIndices)
    }

    @Test
    fun triesTd3First() {
        val result = locate(td1 + td3)

        assertEquals(td3.joinToString(""), result.mrz)
        assertEquals(1, result.candidatesTried)
    }

    @Test
    fun findsTd1() {
        assertEquals(td1.joinToString(""), locate(listOf("noise") + td1).mrz)
    }

    @Test
    fun skipsCandidatesWithNonAsciiNoiseWithoutTryingThem() {
        val noisy = td3[0].replaceFirst('<', 'Å')

        val result = locate(listOf(noisy, td3[1]))

        assertNull(result.mrz)
        assertEquals(0, result.candidatesTried)
    }

    @Test
    fun slidesPastAnInvalidCandidate() {
        val result = locate(listOf("X".repeat(44)) + td3)

        assertEquals(listOf(1, 2), result.matchedIndices)
        assertEquals(2, result.candidatesTried)
    }
}
