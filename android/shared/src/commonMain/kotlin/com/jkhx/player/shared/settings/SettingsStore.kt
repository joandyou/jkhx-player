package com.jkhx.player.shared.settings

/**
 * Cross-platform key-value preferences store (SharedPreferences on Android, NSUserDefaults on iOS).
 */
expect object SettingsStore {
    fun getString(key: String, default: String = ""): String
    fun putString(key: String, value: String)
    fun getInt(key: String, default: Int = 0): Int
    fun putInt(key: String, value: Int)
    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
}
