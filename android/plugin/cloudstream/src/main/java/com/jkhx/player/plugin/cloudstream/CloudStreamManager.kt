package com.jkhx.player.plugin.cloudstream

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.util.Log
import com.jkhx.player.core.model.PluginManifest
import com.jkhx.player.core.network.HttpBridgeClient
import com.jkhx.player.plugin.api.LoadedPlugin
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.PathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStreamReader
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class CloudStreamManager(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val req = chain.request()
            // Bọc Throwable từ interceptor của plugin .cs3 thành IOException tránh crash thread OkHttp
            try {
                val resp = chain.proceed(req)
                val cfMitigated = resp.header("cf-mitigated")
                if (resp.code >= 400 || !cfMitigated.isNullOrBlank()) {
                    Log.w(
                        "CloudStreamHttp",
                        "${req.method} ${req.url} -> HTTP ${resp.code}" +
                            (resp.header("Server")?.let { " [Server=$it]" } ?: "") +
                            (cfMitigated?.let { " [cf-mitigated=$it]" } ?: "")
                    )
                }
                resp
            } catch (e: java.io.IOException) {
                Log.e("CloudStreamHttp", "${req.method} ${req.url} -> IOException: ${e.message}")
                throw e
            } catch (t: Throwable) {
                Log.e("CloudStreamHttp", "${req.method} ${req.url} -> ${t::class.java.simpleName}: ${t.message}")
                throw java.io.IOException(t)
            }
        }
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                okhttp3.Dns.SYSTEM.lookup(hostname).sortedBy { it is java.net.Inet6Address }
        })
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .proxySelector(object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> {
                val proxy = HttpBridgeClient.globalProxyProvider?.invoke()
                val shouldProxy = proxy != null && HttpBridgeClient.shouldUseProxyForHost(uri?.host)
                return if (shouldProxy) listOf(proxy!!) else listOf(Proxy.NO_PROXY)
            }
            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {}
        })
        .proxyAuthenticator(HttpBridgeClient.buildGlobalProxyAuthenticator())
        .build().also { client ->
            HttpBridgeClient.registerProxyChangeListener {
                client.connectionPool.evictAll()
            }
        }

    private val baseDir = File(context.filesDir, "cs3_plugins").apply { mkdirs() }
    private val repoCacheDir = File(baseDir, "repo_cache").apply { mkdirs() }
    private val reposFile = File(baseDir, "repos.json")
    private val installedFile = File(baseDir, "installed.json")

    private val _repos = MutableStateFlow(readRepos())
    val repos: StateFlow<List<SavedCs3Repo>> = _repos.asStateFlow()

    private val _installedPlugins = MutableStateFlow(readInstalled())
    val installedPlugins: StateFlow<List<InstalledCs3Plugin>> = _installedPlugins.asStateFlow()

    private val loadedPluginIdsByInternalName = mutableMapOf<String, List<String>>()
    private val hostToPluginId = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val repoPluginsMemoryCache = mutableMapOf<String, List<Cs3SitePlugin>>()
    private val openSettingsByKey = mutableMapOf<String, (Context) -> Unit>()
    private val _settingsCapableKeys = MutableStateFlow<Set<String>>(emptySet())
    val settingsCapableKeys: StateFlow<Set<String>> = _settingsCapableKeys.asStateFlow()

    fun findPluginIdForHost(host: String): String? {
        val clean = host.trim().lowercase()
        if (clean.isBlank()) return null
        hostToPluginId[clean]?.let { return it }
        return hostToPluginId.entries.firstOrNull { (k, _) ->
            clean == k || clean.endsWith(".$k")
        }?.value
    }

    fun hasOpenSettings(key: String): Boolean =
        openSettingsByKey.containsKey(key.trim().lowercase())

    fun openPluginSettings(key: String, activityContext: Context): Result<Unit> {
        val callback = openSettingsByKey[key.trim().lowercase()]
            ?: return Result.failure(Exception("Plugin không có mục cài đặt cấu hình riêng"))
        return try {
            callback.invoke(activityContext)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "openPluginSettings failed for $key", t)
            Result.failure(Exception(t.message ?: t::class.java.simpleName, t))
        }
    }

    init {
        CloudStreamApp.context = context.applicationContext
        runCatching {
            app.baseClient = httpClient
        }
        runCatching {
            com.lagradost.cloudstream3.insecureApp.baseClient = httpClient
        }
    }

    private fun readRepos(): List<SavedCs3Repo> {
        if (!reposFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedCs3Repo>>(reposFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun saveRepos(list: List<SavedCs3Repo>) {
        _repos.value = list
        runCatching { reposFile.writeText(json.encodeToString(list)) }
    }

    private fun readInstalled(): List<InstalledCs3Plugin> {
        if (!installedFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<InstalledCs3Plugin>>(installedFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun saveInstalled(list: List<InstalledCs3Plugin>) {
        _installedPlugins.value = list
        runCatching { installedFile.writeText(json.encodeToString(list)) }
    }

    private fun cacheFileForRepo(repoUrl: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(repoUrl.trim().lowercase().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(repoCacheDir, "$digest.json")
    }

    fun getCachedRepoPlugins(repoUrl: String): List<Cs3SitePlugin> {
        val key = repoUrl.trim().lowercase()
        repoPluginsMemoryCache[key]?.let { if (it.isNotEmpty()) return it }
        val file = cacheFileForRepo(repoUrl)
        if (!file.exists()) return emptyList()
        val parsed = runCatching {
            json.decodeFromString<List<Cs3SitePlugin>>(file.readText())
        }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) {
            repoPluginsMemoryCache[key] = parsed
        }
        return parsed
    }

    private fun saveCachedRepoPlugins(repoUrl: String, list: List<Cs3SitePlugin>) {
        val key = repoUrl.trim().lowercase()
        repoPluginsMemoryCache[key] = list
        runCatching {
            cacheFileForRepo(repoUrl).writeText(json.encodeToString(list))
        }
    }

    private fun fetchString(url: String, retries: Int = 2): String {
        var lastError: Throwable? = null
        for (attempt in 0..retries) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Connection", "close")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}: $url")
                    return resp.body?.string() ?: throw Exception("Empty response: $url")
                }
            } catch (e: java.io.IOException) {
                lastError = e
                if (attempt < retries) {
                    runCatching { Thread.sleep(400L * (attempt + 1)) }
                }
            }
        }
        throw lastError ?: Exception("Failed to fetch $url")
    }

    suspend fun addRepository(repoUrl: String): Result<SavedCs3Repo> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = repoUrl.trim()
            val body = fetchString(cleanUrl)
            val manifest = json.decodeFromString<Cs3RepoManifest>(body)
            val saved = SavedCs3Repo(
                url = cleanUrl,
                name = manifest.name,
                iconUrl = manifest.iconUrl,
                description = manifest.description
            )
            val updated = _repos.value.filterNot { it.url.equals(cleanUrl, ignoreCase = true) } + saved
            saveRepos(updated)
            // Warm-up cache danh sách plugin ngay khi thêm repo để lần mở đầu tiên không bị chờ
            runCatching {
                val allPlugins = mutableListOf<Cs3SitePlugin>()
                for (listUrl in manifest.pluginLists) {
                    val listText = fetchString(listUrl.trim())
                    allPlugins.addAll(json.decodeFromString<List<Cs3SitePlugin>>(listText))
                }
                val distinct = allPlugins.distinctBy { it.internalName }
                if (distinct.isNotEmpty()) saveCachedRepoPlugins(cleanUrl, distinct)
            }
            Result.success(saved)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun removeRepository(repoUrl: String) {
        val key = repoUrl.trim().lowercase()
        repoPluginsMemoryCache.remove(key)
        runCatching { cacheFileForRepo(repoUrl).delete() }
        saveRepos(_repos.value.filterNot { it.url.equals(repoUrl, ignoreCase = true) })
    }

    suspend fun fetchRepoPlugins(
        repoUrl: String,
        forceRefresh: Boolean = false
    ): Result<List<Cs3SitePlugin>> = withContext(Dispatchers.IO) {
        val cleanUrl = repoUrl.trim()
        if (!forceRefresh) {
            val cached = getCachedRepoPlugins(cleanUrl)
            if (cached.isNotEmpty()) {
                return@withContext Result.success(cached)
            }
        }
        try {
            val manifest = json.decodeFromString<Cs3RepoManifest>(fetchString(cleanUrl))
            val allPlugins = mutableListOf<Cs3SitePlugin>()
            for (listUrl in manifest.pluginLists) {
                val listText = fetchString(listUrl.trim())
                val items = json.decodeFromString<List<Cs3SitePlugin>>(listText)
                allPlugins.addAll(items)
            }
            val distinct = allPlugins.distinctBy { it.internalName }
            if (distinct.isNotEmpty()) {
                saveCachedRepoPlugins(cleanUrl, distinct)
            }
            Result.success(distinct)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun installPlugin(
        repoUrl: String,
        sitePlugin: Cs3SitePlugin
    ): Result<List<Pair<PluginManifest, LoadedPlugin>>> = withContext(Dispatchers.IO) {
        try {
            if (sitePlugin.isUtilityPlugin) {
                return@withContext Result.failure(
                    Exception("Plugin tiện ích hệ thống (${sitePlugin.name}) không hỗ trợ trên JKHX Player")
                )
            }

            val safeFileName = sitePlugin.internalName.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".cs3"
            val targetFile = File(baseDir, safeFileName)
            val tmpFile = File(baseDir, "$safeFileName.tmp")

            val req = Request.Builder().url(sitePlugin.url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("Không tải được plugin (HTTP ${resp.code})")
                val body = resp.body ?: throw Exception("Tệp plugin rỗng")
                tmpFile.outputStream().use { out -> body.byteStream().copyTo(out) }
            }

            val expectedHash = sitePlugin.fileHash?.removePrefix("sha256-")?.trim()
            if (!expectedHash.isNullOrBlank()) {
                val actualHash = sha256Hex(tmpFile)
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    tmpFile.delete()
                    throw Exception("Lỗi kiểm tra mã băm SHA-256 cho ${sitePlugin.name}")
                }
            }

            if (targetFile.exists()) {
                runCatching { targetFile.setWritable(true) }
                targetFile.delete()
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }

            val record = InstalledCs3Plugin(
                internalName = sitePlugin.internalName,
                name = sitePlugin.name,
                repoUrl = repoUrl,
                pluginUrl = sitePlugin.url,
                version = sitePlugin.version,
                filePath = targetFile.absolutePath,
                iconUrl = sitePlugin.iconUrl,
                language = sitePlugin.language ?: "vi",
                isEnabled = true
            )

            val loaded = loadPluginFile(targetFile, record)
            val updatedInstalled = _installedPlugins.value
                .filterNot { it.internalName.equals(record.internalName, ignoreCase = true) } + record
            saveInstalled(updatedInstalled)

            Result.success(loaded)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to install ${sitePlugin.internalName}", e)
            Result.failure(e)
        }
    }

    fun uninstallPlugin(internalName: String): List<String> {
        val existing = _installedPlugins.value.firstOrNull { it.internalName.equals(internalName, ignoreCase = true) }
        val removedIds = loadedPluginIdsByInternalName.remove(internalName).orEmpty().ifEmpty {
            listOf(CloudStreamPluginWrapper.makePluginId(internalName))
        }
        openSettingsByKey.remove(internalName.trim().lowercase())
        removedIds.forEach { openSettingsByKey.remove(it.trim().lowercase()) }
        _settingsCapableKeys.value = openSettingsByKey.keys.toSet()
        if (existing != null) {
            val file = File(existing.filePath)
            runCatching { file.setWritable(true) }
            runCatching { file.delete() }
        }
        saveInstalled(_installedPlugins.value.filterNot { it.internalName.equals(internalName, ignoreCase = true) })
        return removedIds
    }

    suspend fun loadAllInstalledPlugins(): List<Pair<PluginManifest, LoadedPlugin>> = withContext(Dispatchers.IO) {
        val result = mutableListOf<Pair<PluginManifest, LoadedPlugin>>()
        for (record in _installedPlugins.value) {
            if (!record.isEnabled) continue
            val file = File(record.filePath)
            if (!file.exists()) continue
            try {
                result.addAll(loadPluginFile(file, record))
            } catch (e: Throwable) {
                Log.e(TAG, "Error loading installed cs3 plugin ${record.internalName}: ${e.message}")
            }
        }
        result
    }

    private fun loadPluginFile(
        file: File,
        record: InstalledCs3Plugin
    ): List<Pair<PluginManifest, LoadedPlugin>> {
        // Android 14+ yêu cầu tệp DEX nạp động phải chỉ đọc
        runCatching { file.setReadOnly() }

        val loader = PathClassLoader(file.absolutePath, context.classLoader)
        val manifestJsonText = loader.getResourceAsStream("manifest.json")?.use { stream ->
            InputStreamReader(stream).readText()
        } ?: throw Exception("Không tìm thấy manifest.json trong ${file.name}")

        val csManifest = json.decodeFromString<BasePlugin.Manifest>(manifestJsonText)
        val className = csManifest.pluginClassName
            ?: throw Exception("Thiếu pluginClassName trong ${file.name}")

        val pluginClass = loader.loadClass(className)
        val instance = pluginClass.getDeclaredConstructor().newInstance() as BasePlugin
        instance.filename = file.absolutePath

        if (csManifest.requiresResources && instance is Plugin) {
            runCatching {
                val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
                val addAssetPath = AssetManager::class.java.getMethod("addAssetPath", String::class.java)
                addAssetPath.invoke(assets, file.absolutePath)
                @Suppress("DEPRECATION")
                instance.resources = Resources(
                    assets,
                    context.resources.displayMetrics,
                    context.resources.configuration
                )
            }
        }

        val beforeCount = APIHolder.allProviders.size
        if (instance is Plugin) {
            instance.load(context)
        } else {
            instance.load()
        }

        val newApis: List<MainAPI> = APIHolder.allProviders.drop(beforeCount)
        if (newApis.isEmpty()) {
            throw Exception("Plugin ${record.name} không đăng ký MainAPI nào")
        }

        val wrapped = newApis.mapIndexed { idx, api ->
            val key = if (idx == 0) record.internalName else "${record.internalName}_$idx"
            val wrapper = CloudStreamPluginWrapper(
                api = api,
                pluginKey = key,
                version = "v${csManifest.version ?: record.version}"
            )
            runCatching {
                val mainHost = URI(api.mainUrl.trim()).host?.lowercase()
                if (!mainHost.isNullOrBlank()) {
                    hostToPluginId[mainHost] = wrapper.id
                    hostToPluginId[mainHost.removePrefix("www.")] = wrapper.id
                }
            }
            val jkhxManifest = PluginManifest(
                id = wrapper.id,
                name = wrapper.name,
                version = wrapper.version,
                author = "CloudStream",
                description = "CloudStream (.cs3): ${record.name}",
                language = record.language ?: "vi",
                iconUrl = record.iconUrl,
                repoUrl = record.repoUrl,
                enabled = record.isEnabled,
                hasCatalogs = api.mainPage.isNotEmpty()
            )
            jkhxManifest to (wrapper as LoadedPlugin)
        }

        loadedPluginIdsByInternalName[record.internalName] = wrapped.map { it.first.id }
        val settingsFn = (instance as? Plugin)?.openSettings
        if (settingsFn != null) {
            openSettingsByKey[record.internalName.trim().lowercase()] = settingsFn
            wrapped.forEach { (m, _) ->
                openSettingsByKey[m.id.trim().lowercase()] = settingsFn
            }
            _settingsCapableKeys.value = openSettingsByKey.keys.toSet()
        }
        return wrapped
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(8192)
            var r = fis.read(buf)
            while (r != -1) {
                digest.update(buf, 0, r)
                r = fis.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "CloudStreamManager"
    }
}
