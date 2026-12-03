package com.jkhx.player.shared.diagnostics

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.database.getIosInstance

actual fun getPlatformDatabase(): AppDatabase? = AppDatabase.getIosInstance()
