package com.jkhx.player.plugin.manager

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLock
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataUsingEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

actual class PlatformLock actual constructor() {
    private val delegate = NSLock()
    actual fun lock() = delegate.lock()
    actual fun unlock() = delegate.unlock()
}

@OptIn(ExperimentalForeignApi::class)
actual object PluginFileStore {
    actual fun defaultPluginsDirPath(): String {
        val docUrl = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null
        )
        val base = docUrl?.path ?: "/tmp"
        val pluginsDir = "$base/jkhx_plugins"
        ensureDir(pluginsDir)
        return pluginsDir
    }

    actual fun joinPath(parent: String, child: String): String =
        if (parent.endsWith("/")) "$parent$child" else "$parent/$child"

    actual fun ensureDir(path: String) {
        NSFileManager.defaultManager.createDirectoryAtPath(
            path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null
        )
    }

    actual fun exists(path: String): Boolean =
        NSFileManager.defaultManager.fileExistsAtPath(path)

    actual fun readText(path: String): String? {
        if (!exists(path)) return null
        return NSString.stringWithContentsOfFile(
            path,
            encoding = NSUTF8StringEncoding,
            error = null
        )
    }

    actual fun writeText(path: String, content: String) {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            ensureDir(parent)
        }
        val data = (content as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        data.writeToFile(path, atomically = true)
    }

    actual fun listSubdirNames(dirPath: String): List<String> {
        val fm = NSFileManager.defaultManager
        val items = fm.contentsOfDirectoryAtPath(dirPath, error = null) ?: return emptyList()
        return items.mapNotNull { item ->
            val name = item as? String ?: return@mapNotNull null
            val fullPath = joinPath(dirPath, name)
            val attrs = fm.attributesOfItemAtPath(fullPath, error = null)
            val fileType = attrs?.get("NSFileType") as? String
            if (fileType == "NSFileTypeDirectory") name else null
        }
    }

    actual fun deleteRecursively(path: String) {
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(path)) {
            fm.removeItemAtPath(path, error = null)
        }
    }
}
