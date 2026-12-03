package com.jkhx.player.core.database

import android.content.Context
import androidx.room.Room
import kotlin.concurrent.Volatile

@Volatile
private var androidDbInstance: AppDatabase? = null

actual fun dbCurrentTimeMillis(): Long = System.currentTimeMillis()

fun AppDatabase.Companion.getInstance(context: Context): AppDatabase {
    return androidDbInstance ?: synchronized(this) {
        androidDbInstance ?: Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "jkhx_player.db"
        )
            .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
            .also { androidDbInstance = it }
    }
}
