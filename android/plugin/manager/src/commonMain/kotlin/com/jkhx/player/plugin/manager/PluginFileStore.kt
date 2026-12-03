package com.jkhx.player.plugin.manager

expect class PlatformLock() {
    fun lock()
    fun unlock()
}

inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

expect object PluginFileStore {
    fun defaultPluginsDirPath(): String
    fun joinPath(parent: String, child: String): String
    fun ensureDir(path: String)
    fun exists(path: String): Boolean
    fun readText(path: String): String?
    fun writeText(path: String, content: String)
    fun listSubdirNames(dirPath: String): List<String>
    fun deleteRecursively(path: String)
}
