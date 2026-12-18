package io.github.gmrtd.android

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Serializes every call into gmrtd's Go runtime. Every call into `io.github.gmrtd.mobile` from
 * this library must go through [serialized].
 *
 * gmrtd guards its own objects, and the crashes that led GmrtdKit (iOS) to add the same lock
 * (gmrtd #433 and #464) were fixed in gmrtd and the Go toolchain. The lock stays as defense in
 * depth, because a Go runtime crash aborts the whole app and no exception handler can catch it.
 * It can't cover everything: gomobile releases Go objects from its own reference-queue thread
 * when the JVM collects their Java proxies.
 */
internal object GmrtdRuntime {
    @PublishedApi
    internal val lock: ReentrantLock = ReentrantLock()

    internal inline fun <T> serialized(block: () -> T): T = lock.withLock(block)
}
