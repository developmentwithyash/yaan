package com.yaan.core.data.db

internal expect class MetricsLock() {
    fun <T> withLock(block: () -> T): T
}
