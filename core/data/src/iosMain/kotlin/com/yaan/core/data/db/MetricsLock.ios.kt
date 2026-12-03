package com.yaan.core.data.db

import platform.Foundation.NSRecursiveLock

internal actual class MetricsLock actual constructor() {
    private val lock = NSRecursiveLock()

    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }
}
