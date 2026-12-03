package com.jkhx.player.shared.settings

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

actual object SettingsStore {
    private var prefs: SharedPreferences? = null
    private val fallback = ConcurrentHashMap<String, Any>()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("jkhx_shared_settings", Context.MODE_PRIVATE)
        }
    }

    actual fun getString(key: String, default: String): String {
        val p = prefs
        return if (p != null) p.getString(key, default) ?: default else (fallback[key] as? String ?: default)
    }

    actual fun putString(key: String, value: String) {
        val p = prefs
        if (p != null) p.edit().putString(key, value).apply() else fallback[key] = value
    }

    actual fun getInt(key: String, default: Int): Int {
        val p = prefs
        return if (p != null) p.getInt(key, default) else (fallback[key] as? Int ?: default)
    }

    actual fun putInt(key: String, value: Int) {
        val p = prefs
        if (p != null) p.edit().putInt(key, value).apply() else fallback[key] = value
    }

    actual fun getBoolean(key: String, default: Boolean): Boolean {
        val p = prefs
        return if (p != null) p.getBoolean(key, default) else (fallback[key] as? Boolean ?: default)
    }

    actual fun putBoolean(key: String, value: Boolean) {
        val p = prefs
        if (p != null) p.edit().putBoolean(key, value).apply() else fallback[key] = value
    }

    actual fun remove(key: String) {
        val p = prefs
        if (p != null) p.edit().remove(key).apply() else fallback.remove(key)
    }
}
