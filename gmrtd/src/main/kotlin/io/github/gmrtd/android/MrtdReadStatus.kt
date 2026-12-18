package io.github.gmrtd.android

import android.content.Context
import io.github.gmrtd.mobile.Mobile

/**
 * Progress of a read, as reported to the `onStatus` callback of [MrtdReader.read]. The cases
 * mirror the phases gmrtd reports, so an app with its own UI can tell every stage apart.
 */
public sealed class MrtdReadStatus {
    public data object Connecting : MrtdReadStatus()
    public data object ReadingCardAccess : MrtdReadStatus()
    public data object Pace : MrtdReadStatus()
    public data object Bac : MrtdReadStatus()
    public data object ReadingDir : MrtdReadStatus()
    public data object ReadingSecurityObject : MrtdReadStatus()
    public data object ReadingCommonData : MrtdReadStatus()
    public data class ReadingDataGroup(public val dataGroup: Int) : MrtdReadStatus()
    public data object ActiveAuthentication : MrtdReadStatus()
    public data object ChipAuthentication : MrtdReadStatus()
    public data object VerifyingDocument : MrtdReadStatus()
    public data object PassiveAuthentication : MrtdReadStatus()
    public data object Finished : MrtdReadStatus()

    /** A phase reported by a newer gmrtd than this library knows about. */
    public data class Other(public val phase: Int) : MrtdReadStatus()

    /**
     * Built-in English text for this status. It comes from the `gmrtd_status_*` string
     * resources, which an app can override or translate like its own.
     */
    public fun displayMessage(context: Context): String = when (this) {
        Connecting -> context.getString(R.string.gmrtd_status_connecting)
        ReadingCardAccess -> context.getString(R.string.gmrtd_status_reading_card_access)
        Pace -> context.getString(R.string.gmrtd_status_pace)
        Bac -> context.getString(R.string.gmrtd_status_bac)
        ReadingDir -> context.getString(R.string.gmrtd_status_reading_dir)
        ReadingSecurityObject -> context.getString(R.string.gmrtd_status_reading_security_object)
        ReadingCommonData -> context.getString(R.string.gmrtd_status_reading_common_data)
        is ReadingDataGroup -> when (dataGroup) {
            1 -> context.getString(R.string.gmrtd_status_reading_identity)
            2 -> context.getString(R.string.gmrtd_status_reading_photo)
            else -> context.getString(R.string.gmrtd_status_reading_data_group, dataGroup)
        }
        ActiveAuthentication -> context.getString(R.string.gmrtd_status_active_authentication)
        ChipAuthentication -> context.getString(R.string.gmrtd_status_chip_authentication)
        VerifyingDocument -> context.getString(R.string.gmrtd_status_verifying_document)
        PassiveAuthentication -> context.getString(R.string.gmrtd_status_passive_authentication)
        Finished -> context.getString(R.string.gmrtd_status_finished)
        is Other -> context.getString(R.string.gmrtd_status_other)
    }

    internal companion object {
        fun classify(phase: Long, dataGroup: Long): MrtdReadStatus = when (phase) {
            Mobile.STATUS_PHASE_CONNECTING -> Connecting
            Mobile.STATUS_PHASE_READING_CARD_ACCESS -> ReadingCardAccess
            Mobile.STATUS_PHASE_ACCESS_CONTROL_PACE -> Pace
            Mobile.STATUS_PHASE_ACCESS_CONTROL_BAC -> Bac
            Mobile.STATUS_PHASE_READING_DIR -> ReadingDir
            Mobile.STATUS_PHASE_READING_SECURITY_OBJECT -> ReadingSecurityObject
            Mobile.STATUS_PHASE_READING_COMMON_DATA -> ReadingCommonData
            Mobile.STATUS_PHASE_READING_DATA_GROUP -> ReadingDataGroup(dataGroup.toInt())
            Mobile.STATUS_PHASE_ACTIVE_AUTHENTICATION -> ActiveAuthentication
            Mobile.STATUS_PHASE_CHIP_AUTHENTICATION -> ChipAuthentication
            Mobile.STATUS_PHASE_VERIFYING_DOCUMENT -> VerifyingDocument
            Mobile.STATUS_PHASE_PASSIVE_AUTHENTICATION -> PassiveAuthentication
            Mobile.STATUS_PHASE_FINISHED -> Finished
            else -> Other(phase.toInt())
        }
    }
}
