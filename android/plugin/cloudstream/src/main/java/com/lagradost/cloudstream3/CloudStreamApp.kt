package com.lagradost.cloudstream3

import android.content.Context
import android.content.SharedPreferences
import com.lagradost.cloudstream3.utils.DataStore.getKey
import com.lagradost.cloudstream3.utils.DataStore.removeKey
import com.lagradost.cloudstream3.utils.DataStore.setKey
import java.lang.ref.WeakReference

class CloudStreamApp {
    companion object {
        private var contextRef: WeakReference<Context>? = null

        var context: Context?
            get() = contextRef?.get()
            set(value) {
                contextRef = value?.let { WeakReference(it.applicationContext ?: it) }
            }

        fun getSharedPrefs(): SharedPreferences? {
            return context?.getSharedPreferences("jkhx_cs3_datastore", Context.MODE_PRIVATE)
        }

        fun <T : Any> getKey(path: String, valueType: Class<T>): T? {
            return context?.getKey(path, valueType)
        }

        fun <T : Any> getKey(folder: String, path: String, valueType: Class<T>): T? {
            return context?.getKey("$folder/$path", valueType)
        }

        inline fun <reified T : Any> getKey(path: String): T? {
            return context?.getKey(path, T::class.java)
        }

        inline fun <reified T : Any> getKey(folder: String, path: String): T? {
            return context?.getKey("$folder/$path", T::class.java)
        }

        fun <T> setKey(path: String, value: T) {
            context?.setKey(path, value)
        }

        fun <T> setKey(folder: String, path: String, value: T) {
            context?.setKey("$folder/$path", value)
        }

        fun removeKey(path: String) {
            context?.removeKey(path)
        }

        fun removeKey(folder: String, path: String) {
            context?.removeKey("$folder/$path")
        }
    }
}
