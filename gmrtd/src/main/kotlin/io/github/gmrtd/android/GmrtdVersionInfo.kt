package io.github.gmrtd.android

import androidx.annotation.WorkerThread
import io.github.gmrtd.mobile.Mobile

/** Versions of this library and of the gmrtd Go library it embeds. */
public object GmrtdVersionInfo {
    /** This library's version. */
    public const val library: String = BuildConfig.VERSION_NAME

    /** The embedded gmrtd's version, read from gmrtd itself rather than from build configuration. */
    @JvmStatic
    public val core: String
        @WorkerThread get() = GmrtdRuntime.serialized { Mobile.version() }
}

/** A readable description of a known ICAO or PKI OID, e.g. "2.23.136.1.1.1", or "" if unknown. */
@WorkerThread
public fun oidDescription(oid: String): String = GmrtdRuntime.serialized { Mobile.oidDesc(oid) }
