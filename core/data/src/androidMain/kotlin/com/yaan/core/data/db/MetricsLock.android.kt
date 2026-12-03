package com.yaan.core.data.db

internal actual class MetricsLock actual constructor() {
    actual fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}
