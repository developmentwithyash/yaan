package com.yaan.core.data.db

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver

actual class DatabaseDriverFactory {
    actual fun createDriver(): SqlDriver {
        val driver = NativeSqliteDriver(
            schema = YaanDatabase.Schema,
            name = "yaan_vault.db"
        )
        DatabaseDriverFactoryHelper.enableForeignKeys(driver)
        return driver
    }
}
