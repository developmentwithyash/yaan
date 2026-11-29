package com.yaan.core.data.db

import app.cash.sqldelight.db.SqlDriver

/**
 * Platform expect declaration for SQLite driver creation.
 */
expect class DatabaseDriverFactory {
    fun createDriver(): SqlDriver
}

object DatabaseDriverFactoryHelper {
    fun enableForeignKeys(driver: SqlDriver) {
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)
    }
}
