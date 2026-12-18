@file:JvmName("Mrz")

package io.github.gmrtd.android

import androidx.annotation.WorkerThread
import io.github.gmrtd.mobile.Mobile

/**
 * Whether [mrz] is a structurally valid MRZ (TD1, TD2 or TD3: characters and check digits). No
 * chip access. Characters outside the check digits' coverage, such as the name, can still be
 * wrong.
 */
@WorkerThread
public fun isValidMrz(mrz: String): Boolean = GmrtdRuntime.serialized {
    try {
        Mobile.newPasswordMrz(mrz)
        true
    } catch (e: Exception) {
        false
    }
}

/** The result of [locateMrz]. */
public class MrzLocateResult internal constructor(
    /** The MRZ found, lines joined together, or `null`. */
    public val mrz: String?,
    /** Indices of the lines whose length matches some MRZ format. */
    public val potentialIndices: List<Int>,
    /** Indices of the lines that make up [mrz]; empty if none was found. */
    public val matchedIndices: List<Int>,
    public val candidatesTried: Int,
)

/**
 * Looks for a structurally valid MRZ in text lines, e.g. OCR output, trying TD3 (passports, the
 * most common) first, then TD1 and TD2. A match passes [isValidMrz], so its check digits are
 * right, but fields outside the check digits' coverage can still be wrong.
 */
@WorkerThread
public fun locateMrz(lines: List<String>): MrzLocateResult = locateMrz(lines, ::isValidMrz)

private class MrzFormat(val lineLength: Int, val lineCount: Int)

private val MRZ_FORMATS = listOf(
    MrzFormat(lineLength = 44, lineCount = 2), // TD3
    MrzFormat(lineLength = 30, lineCount = 3), // TD1
    MrzFormat(lineLength = 36, lineCount = 2), // TD2
)

internal fun locateMrz(lines: List<String>, isValid: (String) -> Boolean): MrzLocateResult {
    val potential = lines.indices.filter { index -> MRZ_FORMATS.any { it.lineLength == lines[index].length } }
    var tried = 0
    for (format in MRZ_FORMATS) {
        val candidates = potential.filter { lines[it].length == format.lineLength }
        for (start in 0..candidates.size - format.lineCount) {
            val indices = candidates.subList(start, start + format.lineCount)
            val mrz = indices.joinToString("") { lines[it] }
            // gmrtd checks an MRZ's length in UTF-8 bytes, so a single non-ASCII character of OCR
            // noise would make it reject the candidate's length rather than its content.
            if (mrz.toByteArray(Charsets.UTF_8).size != format.lineLength * format.lineCount) continue
            tried++
            if (isValid(mrz)) return MrzLocateResult(mrz, potential, indices.toList(), tried)
        }
    }
    return MrzLocateResult(null, potential, emptyList(), tried)
}
