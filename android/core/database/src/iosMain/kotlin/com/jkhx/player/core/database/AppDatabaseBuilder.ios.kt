package com.jkhx.player.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970

private val iosDbLock = NSLock()
private var iosDbInstance: AppDatabase? = null

actual fun dbCurrentTimeMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1000.0).toLong()

@OptIn(ExperimentalForeignApi::class)
fun AppDatabase.Companion.getIosInstance(): AppDatabase {
    iosDbInstance?.let { return it }
    iosDbLock.lock()
    return try {
        iosDbInstance ?: run {
            val docUrl = NSFileManager.defaultManager.URLForDirectory(
                directory = NSDocumentDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = null
            )
            val dbPath = "${requireNotNull(docUrl?.path)}/jkhx_player.db"
            Room.databaseBuilder<AppDatabase>(name = dbPath)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                .also { iosDbInstance = it }
        }
    } finally {
        iosDbLock.unlock()
    }
}
