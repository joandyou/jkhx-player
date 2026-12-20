package com.lagradost.cloudstream3.utils

import android.content.Context
import android.content.SharedPreferences
import com.lagradost.cloudstream3.mapper

object DataStore {
    private const val PREFERENCES_NAME = "jkhx_cs3_datastore"

    fun Context.getSharedPrefs(): SharedPreferences {
        return getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    fun getFolderName(folder: String, path: String): String = "$folder/$path"

    fun Context.getKeys(folder: String): List<String> {
        val prefix = folder.trimEnd('/') + "/"
        return getSharedPrefs().all.keys.filter { it.startsWith(prefix) }
    }

    fun Context.containsKey(path: String): Boolean = getSharedPrefs().contains(path)
    fun Context.containsKey(folder: String, path: String): Boolean = containsKey(getFolderName(folder, path))

    fun Context.removeKey(path: String) {
        getSharedPrefs().edit().remove(path).apply()
    }

    fun Context.removeKey(folder: String, path: String) {
        removeKey(getFolderName(folder, path))
    }

    fun <T> Context.setKey(path: String, value: T) {
        val editor = getSharedPrefs().edit()
        when (value) {
            null -> editor.remove(path)
            is String -> editor.putString(path, value)
            is Boolean -> editor.putBoolean(path, value)
            is Int -> editor.putInt(path, value)
            is Long -> editor.putLong(path, value)
            is Float -> editor.putFloat(path, value)
            else -> editor.putString(path, mapper.writeValueAsString(value))
        }
        editor.apply()
    }

    fun <T> Context.setKey(folder: String, path: String, value: T) {
        setKey(getFolderName(folder, path), value)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> Context.getKey(path: String, valueType: Class<T>): T? {
        val prefs = getSharedPrefs()
        if (!prefs.contains(path)) return null
        return try {
            when (valueType) {
                String::class.java -> prefs.getString(path, null) as? T
                Boolean::class.java, java.lang.Boolean::class.java -> prefs.getBoolean(path, false) as? T
                Int::class.java, java.lang.Integer::class.java -> prefs.getInt(path, 0) as? T
                Long::class.java, java.lang.Long::class.java -> prefs.getLong(path, 0L) as? T
                Float::class.java, java.lang.Float::class.java -> prefs.getFloat(path, 0f) as? T
                else -> {
                    val raw = prefs.getString(path, null) ?: return null
                    mapper.readValue(raw, valueType)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun <T : Any> Context.getKey(folder: String, path: String, valueType: Class<T>): T? {
        return getKey(getFolderName(folder, path), valueType)
    }
}
