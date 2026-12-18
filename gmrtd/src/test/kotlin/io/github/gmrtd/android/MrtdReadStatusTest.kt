package io.github.gmrtd.android

import io.github.gmrtd.mobile.Mobile
import org.junit.Assert.assertEquals
import org.junit.Test

class MrtdReadStatusTest {
    @Test
    fun gmrtdPhasesMapToStatuses() {
        val cases = listOf(
            Triple(Mobile.STATUS_PHASE_CONNECTING, 0L, MrtdReadStatus.Connecting),
            Triple(Mobile.STATUS_PHASE_READING_CARD_ACCESS, 0L, MrtdReadStatus.ReadingCardAccess),
            Triple(Mobile.STATUS_PHASE_ACCESS_CONTROL_PACE, 0L, MrtdReadStatus.Pace),
            Triple(Mobile.STATUS_PHASE_ACCESS_CONTROL_BAC, 0L, MrtdReadStatus.Bac),
            Triple(Mobile.STATUS_PHASE_READING_DIR, 0L, MrtdReadStatus.ReadingDir),
            Triple(Mobile.STATUS_PHASE_READING_SECURITY_OBJECT, 0L, MrtdReadStatus.ReadingSecurityObject),
            Triple(Mobile.STATUS_PHASE_READING_COMMON_DATA, 0L, MrtdReadStatus.ReadingCommonData),
            Triple(Mobile.STATUS_PHASE_READING_DATA_GROUP, 2L, MrtdReadStatus.ReadingDataGroup(2)),
            Triple(Mobile.STATUS_PHASE_READING_DATA_GROUP, 14L, MrtdReadStatus.ReadingDataGroup(14)),
            Triple(Mobile.STATUS_PHASE_ACTIVE_AUTHENTICATION, 0L, MrtdReadStatus.ActiveAuthentication),
            Triple(Mobile.STATUS_PHASE_CHIP_AUTHENTICATION, 0L, MrtdReadStatus.ChipAuthentication),
            Triple(Mobile.STATUS_PHASE_VERIFYING_DOCUMENT, 0L, MrtdReadStatus.VerifyingDocument),
            Triple(Mobile.STATUS_PHASE_PASSIVE_AUTHENTICATION, 0L, MrtdReadStatus.PassiveAuthentication),
            Triple(Mobile.STATUS_PHASE_FINISHED, 0L, MrtdReadStatus.Finished),
            Triple(999L, 0L, MrtdReadStatus.Other(999)),
        )
        for ((phase, dataGroup, expected) in cases) {
            assertEquals("$phase/$dataGroup", expected, MrtdReadStatus.classify(phase, dataGroup))
        }
    }
}
