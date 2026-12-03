package com.jkhx.player.plugin.manager

import com.jkhx.player.core.database.dao.PluginDao
import com.jkhx.player.core.database.dao.RepositoryDao
import com.jkhx.player.core.database.dao.StremioAddonDao
import com.jkhx.player.core.network.createKtorClientFromOkHttp
import com.jkhx.player.core.network.stremio.StremioBridgeClient
import com.jkhx.player.plugin.api.PluginRuntime
import com.jkhx.player.plugin.runtime.QuickJsRuntime
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.locks.ReentrantLock

actual class PlatformLock actual constructor() {
    private val delegate = ReentrantLock()
    actual fun lock() = delegate.lock()
    actual fun unlock() = delegate.unlock()
}

actual object PluginFileStore {
    actual fun defaultPluginsDirPath(): String =
        File(System.getProperty("java.io.tmpdir") ?: "/tmp", "jkhx_plugins").absolutePath

    actual fun joinPath(parent: String, child: String): String =
        File(parent, child).absolutePath

    actual fun ensureDir(path: String) {
        val dir = File(path)
        if (!dir.exists()) dir.mkdirs()
    }

    actual fun exists(path: String): Boolean = File(path).exists()

    actual fun readText(path: String): String? = runCatching {
        val f = File(path)
        if (f.exists() && f.isFile) f.readText(Charsets.UTF_8) else null
    }.getOrNull()

    actual fun writeText(path: String, content: String) {
        val f = File(path)
        f.parentFile?.let { if (!it.exists()) it.mkdirs() }
        f.writeText(content, Charsets.UTF_8)
    }

    actual fun listSubdirNames(dirPath: String): List<String> {
        val dir = File(dirPath)
        return dir.listFiles { f -> f.isDirectory }?.map { it.name }.orEmpty()
    }

    actual fun deleteRecursively(path: String) {
        val f = File(path)
        if (f.exists()) f.deleteRecursively()
    }
}

fun PluginManager(
    pluginsDir: File,
    pluginDao: PluginDao? = null,
    repositoryDao: RepositoryDao? = null,
    stremioAddonDao: StremioAddonDao? = null,
    runtime: PluginRuntime = QuickJsRuntime(),
    okHttpClient: OkHttpClient,
    stremioClient: StremioBridgeClient = StremioBridgeClient()
): PluginManager = PluginManager(
    pluginsDirPath = pluginsDir.absolutePath,
    pluginDao = pluginDao,
    repositoryDao = repositoryDao,
    stremioAddonDao = stremioAddonDao,
    runtime = runtime,
    httpClient = createKtorClientFromOkHttp(okHttpClient),
    stremioClient = stremioClient
)
