package com.jkhx.player.shared.diagnostics

import android.content.Context
import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.database.getInstance

private var androidContextRef: Context? = null

fun initSharedAndroidContext(context: Context) {
    androidContextRef = context.applicationContext
}

actual fun getPlatformDatabase(): AppDatabase? =
    androidContextRef?.let { AppDatabase.getInstance(it) }
