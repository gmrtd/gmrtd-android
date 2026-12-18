package io.github.gmrtd.android

import androidx.annotation.WorkerThread
import io.github.gmrtd.mobile.Mobile

public object SampleDocument {
    /**
     * gmrtd's built-in sample document, for UI development and demos without a chip. Its data
     * groups come from ICAO worked examples that don't match its EF.SOD, so Passive
     * Authentication fails, as a realistic example of a rejected document.
     */
    @JvmStatic
    @WorkerThread
    @Throws(Exception::class)
    public fun load(): MrtdReadResult = GmrtdRuntime.serialized {
        val document = Mobile.newSampleDocument()
        val summary = DocumentSummary.fromJson(document.summaryJson())
        val cbor = try {
            document.documentExCbor()
        } catch (e: Exception) {
            null
        }
        MrtdReadResult(cbor, summary, aaChallenge = null)
    }
}
