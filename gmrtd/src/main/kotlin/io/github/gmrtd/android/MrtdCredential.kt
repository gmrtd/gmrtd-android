package io.github.gmrtd.android

import io.github.gmrtd.mobile.Mobile
import io.github.gmrtd.mobile.MrtdPassword

/**
 * The credential used for access control (PACE or BAC) with an MRTD chip.
 *
 * `toString()` never includes the credential, so it can't leak into logs.
 */
public sealed class MrtdCredential {
    /** The full MRZ from the document (TD1, TD2 or TD3), with its lines joined together. */
    public class Mrz(public val mrz: String) : MrtdCredential() {
        override fun toString(): String = "MrtdCredential.Mrz(***)"
    }

    /** The Card Access Number printed on an ID card. A CAN can only be used with PACE. */
    public class Can(public val can: String) : MrtdCredential() {
        override fun toString(): String = "MrtdCredential.Can(***)"
    }

    /**
     * The MRZ fields that access control uses, for when you have them but not the full MRZ (for
     * example, from a source other than OCR of the document). Dates are YYMMDD. The document
     * number is padded or truncated to 9 characters the way the MRZ encodes it. Check digits are
     * computed internally, so pass the raw values.
     */
    public class Mrzi(
        public val documentNumber: String,
        public val dateOfBirth: String,
        public val dateOfExpiry: String,
    ) : MrtdCredential() {
        override fun toString(): String = "MrtdCredential.Mrzi(***)"
    }

    /** Must be called through [GmrtdRuntime.serialized]. */
    internal fun toPassword(): MrtdPassword = when (this) {
        is Mrz -> Mobile.newPasswordMrz(mrz)
        is Can -> Mobile.newPasswordCan(can)
        is Mrzi -> Mobile.newPasswordMrzi(documentNumber, dateOfBirth, dateOfExpiry)
    }
}
