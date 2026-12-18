package io.github.gmrtd.android

import androidx.annotation.WorkerThread
import io.github.gmrtd.mobile.Mobile

public object CscaCertPool {
    /**
     * Loads the CSCA trust anchors that document signatures are verified against: a one-off cost
     * of a few seconds. Call it once at app start, off the main thread.
     *
     * Skipping this doesn't skip the cost: the first read or verification loads the pool itself.
     * Because every gmrtd call is serialized, that load also holds up any other gmrtd call (such
     * as [isValidMrz]) while it runs. Later calls return at once.
     */
    @JvmStatic
    @WorkerThread
    @Throws(Exception::class)
    public fun preload() {
        GmrtdRuntime.serialized { Mobile.preloadCscaCertPool() }
    }
}
