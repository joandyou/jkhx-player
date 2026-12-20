package com.jkhx.player.plugin.manager

import com.jkhx.player.core.database.dao.PluginDao
import com.jkhx.player.core.database.dao.RepositoryDao
import com.jkhx.player.core.database.dao.StremioAddonDao
import com.jkhx.player.core.database.entity.PluginEntity
import com.jkhx.player.core.database.entity.RepositoryEntity
import com.jkhx.player.core.database.entity.StremioAddonEntity
import com.jkhx.player.core.model.*
import com.jkhx.player.core.model.stremio.StremioManifest
import com.jkhx.player.core.network.PlatformSynchronizedMap
import com.jkhx.player.core.network.createPlatformHttpClient
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.stremio.StremioBridgeClient
import com.jkhx.player.plugin.api.LoadedPlugin
import com.jkhx.player.plugin.api.PluginRuntime
import com.jkhx.player.plugin.manager.stremio.StremioPluginWrapper
import com.jkhx.player.plugin.runtime.QuickJsRuntime
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

data class InstalledPluginRecord(
    var manifest: PluginManifest,
    val scriptPath: String,
    var isEnabled: Boolean = true,
    var customDomain: String? = null
)

class PluginManager(
    private val pluginsDirPath: String = PluginFileStore.defaultPluginsDirPath(),
    private val pluginDao: PluginDao? = null,
    private val repositoryDao: RepositoryDao? = null,
    private val stremioAddonDao: StremioAddonDao? = null,
    private val runtime: PluginRuntime = QuickJsRuntime(),
    private val httpClient: HttpClient = createPlatformHttpClient(15_000L, 25_000L),
    private val stremioClient: StremioBridgeClient = StremioBridgeClient()
) : AutoCloseable {

    private val mutex = Mutex()
    private val orderLock = PlatformLock()
    private val installedPlugins = PlatformSynchronizedMap<String, InstalledPluginRecord>()
    private val loadedPlugins = PlatformSynchronizedMap<String, LoadedPlugin>()
    private val knownAdultPluginIds = PlatformSynchronizedMap<String, Boolean>()
    private val knownComicPluginIds = PlatformSynchronizedMap<String, Boolean>()
    private val knownNovelPluginIds = PlatformSynchronizedMap<String, Boolean>()
    private val knownLivePluginIds = PlatformSynchronizedMap<String, Boolean>()

    private val pluginOrderList = mutableListOf<String>()
    private val orderFilePath get() = PluginFileStore.joinPath(pluginsDirPath, "plugins_order.json")

    private fun loadPluginOrder() {
        val raw = PluginFileStore.readText(orderFilePath) ?: return
        try {
            val list = json.decodeFromString<List<String>>(raw)
            pluginOrderList.clear()
            pluginOrderList.addAll(list)
        } catch (_: Exception) {}
    }

    private fun savePluginOrder() {
        try {
            val jsonArray = "[" + pluginOrderList.joinToString(",") { "\"$it\"" } + "]"
            PluginFileStore.writeText(orderFilePath, jsonArray)
        } catch (_: Exception) {}
    }

    private val _isInitialized = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isInitialized: kotlinx.coroutines.flow.StateFlow<Boolean> = _isInitialized
    val isReady: Boolean get() = _isInitialized.value

    private val _pluginsUpdateCounter = kotlinx.coroutines.flow.MutableStateFlow(0)
    val pluginsUpdateCounter: kotlinx.coroutines.flow.StateFlow<Int> = _pluginsUpdateCounter

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    init {
        PluginFileStore.ensureDir(pluginsDirPath)
    }

    suspend fun loadInstalledPlugins() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val tempInstalled = mutableMapOf<String, InstalledPluginRecord>()
            val tempLoaded = mutableMapOf<String, LoadedPlugin>()

            val dbPlugins = pluginDao?.getAllPluginsSync() ?: emptyList()
            val dbPluginIds = dbPlugins.map { it.id }.toSet()

            for (dirName in PluginFileStore.listSubdirNames(pluginsDirPath)) {
                if (dirName !in dbPluginIds) {
                    PluginFileStore.deleteRecursively(PluginFileStore.joinPath(pluginsDirPath, dirName))
                }
            }

            for (entity in dbPlugins) {
                if (entity.isAdult) knownAdultPluginIds[entity.id] = true
                if (entity.isComic) knownComicPluginIds[entity.id] = true
                if (entity.isNovel) knownNovelPluginIds[entity.id] = true
                try {
                    val m = json.decodeFromString<PluginManifest>(entity.manifestJson)
                    if (m.isAdult || m.categoryType == "adult") knownAdultPluginIds[entity.id] = true
                    if (m.isComic || m.categoryType == "comic") knownComicPluginIds[entity.id] = true
                    if (m.isNovel || m.categoryType == "novel") knownNovelPluginIds[entity.id] = true
                    if (m.isLive || m.categoryType == "live") knownLivePluginIds[entity.id] = true
                } catch (_: Exception) {}

                val dirPath = PluginFileStore.joinPath(pluginsDirPath, entity.id)
                val scriptPath = PluginFileStore.joinPath(dirPath, "plugin.js")
                val scriptContent = PluginFileStore.readText(scriptPath)
                if (scriptContent != null) {
                    try {
                        val manifest = json.decodeFromString<PluginManifest>(entity.manifestJson)
                            .copy(customDomain = entity.customDomain)
                        if (manifest.isLive || manifest.categoryType == "live") {
                            knownLivePluginIds[entity.id] = true
                        }
                        val record = InstalledPluginRecord(
                            manifest = manifest,
                            scriptPath = scriptPath,
                            isEnabled = entity.isEnabled,
                            customDomain = entity.customDomain
                        )
                        tempInstalled[entity.id] = record

                        if (entity.isEnabled) {
                            val loaded = runtime.loadPlugin(manifest, scriptContent)
                            tempLoaded[entity.id] = loaded
                        }
                    } catch (e: Exception) {
                        println("[PluginManager] Error loading plugin ${entity.id}: ${e.message}")
                    }
                }
            }

            val dbStremioAddons = stremioAddonDao?.getAllAddonsSync() ?: emptyList()
            for (addonEntity in dbStremioAddons) {
                try {
                    var sManifest = json.decodeFromString<StremioManifest>(addonEntity.manifestJson)
                    val hasMissingOptions = sManifest.catalogs.any { cat ->
                        cat.extra.any { it.name.equals("genre", true) && it.options.isEmpty() }
                    }
                    if (hasMissingOptions) {
                        try {
                            val (freshManifest, rawJson) = stremioClient.fetchManifestWithRaw(addonEntity.url)
                            sManifest = freshManifest
                            stremioAddonDao?.insert(addonEntity.copy(manifestJson = rawJson))
                        } catch (_: Exception) {}
                    }
                    val pluginId = StremioPluginWrapper.makePluginId(sManifest.id)
                    val virtualScriptPath = PluginFileStore.joinPath(pluginsDirPath, "$pluginId/manifest.json")
                    val pluginManifest = PluginManifest(
                        id = pluginId,
                        name = sManifest.name,
                        version = sManifest.version,
                        description = sManifest.description,
                        iconUrl = sManifest.effectiveIconUrl,
                        logo = sManifest.effectiveIconUrl,
                        repoUrl = addonEntity.url,
                        types = sManifest.types.ifEmpty { listOf("movie", "series") },
                        isStremioAddon = true,
                        hasCatalogs = sManifest.catalogs.isNotEmpty(),
                        enabled = addonEntity.isEnabled
                    )
                    val record = InstalledPluginRecord(
                        manifest = pluginManifest,
                        scriptPath = virtualScriptPath,
                        isEnabled = addonEntity.isEnabled,
                        customDomain = null
                    )
                    tempInstalled[pluginId] = record

                    if (addonEntity.isEnabled) {
                        val wrapper = StremioPluginWrapper(
                            manifest = sManifest,
                            manifestUrl = addonEntity.url,
                            client = stremioClient,
                            activeStreamAddonsProvider = { getActiveStreamAddons() }
                        )
                        tempLoaded[pluginId] = wrapper
                    }
                } catch (e: Exception) {
                    println("[PluginManager] Error loading Stremio addon ${addonEntity.url}: ${e.message}")
                }
            }

            repositoryDao?.getAllRepositoriesSync()?.forEach { repoEntity ->
                try {
                    val repoManifest = json.decodeFromString<RepositoryManifest>(repoEntity.manifestJson)
                    repoManifest.allScrapers.forEach { scraper ->
                        if (scraper.isAdult || scraper.categoryType == "adult") knownAdultPluginIds[scraper.id] = true
                        if (scraper.isComic || scraper.categoryType == "comic") knownComicPluginIds[scraper.id] = true
                        if (scraper.isNovel || scraper.categoryType == "novel") knownNovelPluginIds[scraper.id] = true
                        if (scraper.isLive || scraper.categoryType == "live") knownLivePluginIds[scraper.id] = true
                    }
                } catch (_: Exception) {}
            }

            orderLock.withLock {
                loadPluginOrder()
                val currentIds = tempInstalled.keys.toList()
                pluginOrderList.retainAll(currentIds.toSet())
                for (id in currentIds) {
                    if (id !in pluginOrderList) {
                        pluginOrderList.add(id)
                    }
                }
                savePluginOrder()
            }

            installedPlugins.clear()
            tempInstalled.forEach { (k, v) -> installedPlugins[k] = v }
            loadedPlugins.clear()
            tempLoaded.forEach { (k, v) -> loadedPlugins[k] = v }

            _isInitialized.value = true
            _pluginsUpdateCounter.value += 1
        }
    }

    suspend fun addRepository(repoUrl: String, addedAt: Long? = null): RepositoryManifest = withContext(Dispatchers.IO) {
        val manifest = fetchRepository(repoUrl)
        manifest.allScrapers.forEach { scraper ->
            if (scraper.isAdult || scraper.categoryType == "adult") knownAdultPluginIds[scraper.id] = true
            if (scraper.isComic || scraper.categoryType == "comic") knownComicPluginIds[scraper.id] = true
            if (scraper.isNovel || scraper.categoryType == "novel") knownNovelPluginIds[scraper.id] = true
            if (scraper.isLive || scraper.categoryType == "live") knownLivePluginIds[scraper.id] = true
        }
        val manifestJson = json.encodeToString(RepositoryManifest.serializer(), manifest)
        val existingRepo = repositoryDao?.getAllRepositoriesSync()?.firstOrNull { it.url == repoUrl }
        val effectiveAddedAt = when {
            addedAt != null && addedAt > 0L -> addedAt
            existingRepo != null && existingRepo.addedAt > 0L -> existingRepo.addedAt
            else -> currentTimeMillis()
        }
        repositoryDao?.insert(
            RepositoryEntity(
                url = repoUrl,
                name = manifest.name,
                version = manifest.version,
                manifestJson = manifestJson,
                addedAt = effectiveAddedAt
            )
        )
        manifest
    }

    suspend fun removeRepository(repoUrl: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val idsToDelete = mutableSetOf<String>()
            installedValuesSnapshot().filter { it.manifest.repoUrl == repoUrl }.forEach {
                idsToDelete.add(it.manifest.id)
            }
            pluginDao?.getPluginsByRepoUrl(repoUrl)?.forEach {
                idsToDelete.add(it.id)
            }

            for (pluginId in idsToDelete) {
                loadedPlugins.remove(pluginId)?.close()
                installedPlugins.remove(pluginId)
                pluginDao?.delete(pluginId)
                PluginFileStore.deleteRecursively(PluginFileStore.joinPath(pluginsDirPath, pluginId))
            }

            repositoryDao?.delete(repoUrl)
            _pluginsUpdateCounter.value += 1
        }
    }

    suspend fun getRepositories(): List<RepositoryEntity> = withContext(Dispatchers.IO) {
        repositoryDao?.getAllRepositoriesSync() ?: emptyList()
    }

    suspend fun fetchRepository(repoUrl: String): RepositoryManifest = withContext(Dispatchers.IO) {
        val response = httpClient.get(repoUrl)
        if (!response.status.isSuccess()) {
            throw Exception("HTTP ${response.status.value}: Không thể tải manifest từ $repoUrl")
        }
        val body = response.bodyAsText()
        if (body.isEmpty()) throw Exception("Empty repository manifest response")
        json.decodeFromString<RepositoryManifest>(body)
    }

    fun resolveUrl(baseUrl: String, rel: String): String {
        if (rel.startsWith("http://") || rel.startsWith("https://")) return rel
        val lastSlash = baseUrl.lastIndexOf('/')
        val base = if (lastSlash != -1) baseUrl.substring(0, lastSlash + 1) else "$baseUrl/"
        val cleanRel = rel.removePrefix("/")
        return base + cleanRel
    }

    suspend fun installScraper(repoUrl: String, scraper: PluginManifest): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                var activeManifest = scraper
                val subManifestRel = scraper.manifest
                if (!subManifestRel.isNullOrBlank()) {
                    try {
                        val subManifestUrl = resolveUrl(repoUrl, subManifestRel)
                        val subResp = httpClient.get(subManifestUrl)
                        if (subResp.status.isSuccess()) {
                            val subBody = subResp.bodyAsText()
                            if (subBody.isNotBlank()) {
                                val parsed = json.decodeFromString<PluginManifest>(subBody)
                                activeManifest = parsed.copy(
                                    id = scraper.id,
                                    name = scraper.name.ifBlank { parsed.name },
                                    version = scraper.version.ifBlank { parsed.version },
                                    manifest = scraper.manifest,
                                    entry = scraper.entry ?: parsed.entry,
                                    filename = scraper.filename ?: parsed.filename,
                                    logo = scraper.logo ?: parsed.logo,
                                    repoUrl = repoUrl
                                )
                            }
                        }
                    } catch (e: Exception) {
                        println("[PluginManager] Sub-manifest fetch skipped: ${e.message}")
                    }
                }

                val scriptRelative = when {
                    !activeManifest.entry.isNullOrBlank() && activeManifest.entry != "plugin.js" -> activeManifest.entry!!
                    !activeManifest.filename.isNullOrBlank() && activeManifest.filename != "plugin.js" -> activeManifest.filename!!
                    !activeManifest.entry.isNullOrBlank() -> activeManifest.entry!!
                    !activeManifest.filename.isNullOrBlank() -> activeManifest.filename!!
                    else -> "${activeManifest.id}/plugin.js"
                }

                var scriptUrl = resolveUrl(repoUrl, scriptRelative)
                var response = httpClient.get(scriptUrl)

                if (!response.status.isSuccess() && response.status.value == 404 && scriptRelative != "${activeManifest.id}/plugin.js") {
                    val fallbackUrl = resolveUrl(repoUrl, "${activeManifest.id}/plugin.js")
                    val fallbackResp = httpClient.get(fallbackUrl)
                    if (fallbackResp.status.isSuccess()) {
                        scriptUrl = fallbackUrl
                        response = fallbackResp
                    }
                }

                if (!response.status.isSuccess()) {
                    throw Exception("HTTP ${response.status.value}: Không thể tải file scraper từ $scriptUrl")
                }
                val scriptContent = response.bodyAsText()
                if (scriptContent.isEmpty()) {
                    throw Exception("Empty script content from $scriptUrl")
                }

                val targetDir = PluginFileStore.joinPath(pluginsDirPath, activeManifest.id)
                PluginFileStore.ensureDir(targetDir)

                val scriptPath = PluginFileStore.joinPath(targetDir, "plugin.js")
                val manifestPath = PluginFileStore.joinPath(targetDir, "manifest.json")

                val updatedManifest = activeManifest.copy(repoUrl = repoUrl)
                val manifestJson = json.encodeToString(PluginManifest.serializer(), updatedManifest)

                PluginFileStore.writeText(scriptPath, scriptContent)
                PluginFileStore.writeText(manifestPath, manifestJson)

                val entity = PluginEntity(
                    id = activeManifest.id,
                    name = activeManifest.name,
                    version = activeManifest.version,
                    author = activeManifest.author,
                    description = activeManifest.description,
                    logo = activeManifest.logo,
                    filename = activeManifest.filename ?: activeManifest.entry,
                    defaultDomain = activeManifest.defaultDomain,
                    customDomain = activeManifest.customDomain,
                    repoUrl = repoUrl,
                    supportedTypes = (activeManifest.types.ifEmpty { activeManifest.supportedTypes }).joinToString(","),
                    isEnabled = true,
                    isAdult = activeManifest.isAdult,
                    isComic = activeManifest.isComic,
                    isNovel = activeManifest.isNovel,
                    manifestJson = manifestJson
                )
                pluginDao?.insert(entity)
                if (activeManifest.isAdult) knownAdultPluginIds[activeManifest.id] = true
                if (activeManifest.isComic) knownComicPluginIds[activeManifest.id] = true
                if (activeManifest.isNovel || activeManifest.categoryType == "novel") knownNovelPluginIds[activeManifest.id] = true
                if (activeManifest.isLive || activeManifest.categoryType == "live") knownLivePluginIds[activeManifest.id] = true

                val record = InstalledPluginRecord(
                    manifest = updatedManifest,
                    scriptPath = scriptPath,
                    isEnabled = true,
                    customDomain = activeManifest.customDomain
                )
                installedPlugins[activeManifest.id] = record

                loadedPlugins.remove(activeManifest.id)?.close()
                val loaded = runtime.loadPlugin(updatedManifest, scriptContent)
                loadedPlugins[activeManifest.id] = loaded

                orderLock.withLock {
                    if (activeManifest.id !in pluginOrderList) {
                        pluginOrderList.add(activeManifest.id)
                        savePluginOrder()
                    }
                }

                _pluginsUpdateCounter.value += 1
                true
            } catch (e: Exception) {
                println("[PluginManager] Install scraper failed: ${e.message}")
                throw e
            }
        }
    }

    suspend fun uninstallPlugin(pluginId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = installedPlugins[pluginId]
            if (record?.manifest?.isStremioAddon == true) {
                val addonUrl = record.manifest.repoUrl ?: ""
                stremioAddonDao?.delete(addonUrl)
            }
            loadedPlugins.remove(pluginId)?.close()
            installedPlugins.remove(pluginId)
            pluginDao?.delete(pluginId)
            (runtime as? QuickJsRuntime)?.storage?.clear(pluginId)
            val dirPath = PluginFileStore.joinPath(pluginsDirPath, pluginId)
            PluginFileStore.deleteRecursively(dirPath)

            orderLock.withLock {
                pluginOrderList.remove(pluginId)
                savePluginOrder()
            }

            _pluginsUpdateCounter.value += 1
            true
        }
    }

    suspend fun updateCustomDomain(pluginId: String, customDomain: String?) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = installedPlugins[pluginId] ?: return@withLock
            record.customDomain = customDomain
            record.manifest = record.manifest.copy(customDomain = customDomain)
            pluginDao?.updateCustomDomain(pluginId, customDomain)

            val scriptText = if (record.isEnabled) PluginFileStore.readText(record.scriptPath) else null
            if (record.isEnabled && scriptText != null) {
                try {
                    loadedPlugins.remove(pluginId)?.close()
                    val loaded = runtime.loadPlugin(record.manifest, scriptText)
                    loadedPlugins[pluginId] = loaded
                } catch (e: Exception) {
                    println("[PluginManager] Failed to reload plugin after domain change: ${e.message}")
                }
            }
            _pluginsUpdateCounter.value += 1
        }
    }

    suspend fun enablePlugin(pluginId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = installedPlugins[pluginId] ?: return@withLock false
            record.isEnabled = true
            if (record.manifest.isStremioAddon) {
                val addonUrl = record.manifest.repoUrl ?: ""
                stremioAddonDao?.setEnabled(addonUrl, true)
                if (loadedPlugins[pluginId] == null) {
                    val entity = stremioAddonDao?.getAddonByUrl(addonUrl)
                    if (entity != null) {
                        try {
                            val sManifest = json.decodeFromString<StremioManifest>(entity.manifestJson)
                            val wrapper = StremioPluginWrapper(
                                manifest = sManifest,
                                manifestUrl = entity.url,
                                client = stremioClient,
                                activeStreamAddonsProvider = { getActiveStreamAddons() }
                            )
                            loadedPlugins[pluginId] = wrapper
                        } catch (e: Exception) {
                            println("[PluginManager] Failed to load Stremio addon on enable: ${e.message}")
                        }
                    }
                }
            } else {
                pluginDao?.setEnabled(pluginId, true)
                if (loadedPlugins[pluginId] == null) {
                    val scriptText = PluginFileStore.readText(record.scriptPath)
                    if (scriptText != null) {
                        try {
                            val loaded = runtime.loadPlugin(record.manifest, scriptText)
                            loadedPlugins[pluginId] = loaded
                        } catch (e: Exception) {
                            println("[PluginManager] Failed to load plugin on enable: ${e.message}")
                        }
                    }
                }
            }
            _pluginsUpdateCounter.value += 1
            true
        }
    }

    suspend fun disablePlugin(pluginId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = installedPlugins[pluginId] ?: return@withLock false
            record.isEnabled = false
            if (record.manifest.isStremioAddon) {
                val addonUrl = record.manifest.repoUrl ?: ""
                stremioAddonDao?.setEnabled(addonUrl, false)
            } else {
                pluginDao?.setEnabled(pluginId, false)
            }
            loadedPlugins.remove(pluginId)?.close()
            _pluginsUpdateCounter.value += 1
            true
        }
    }

    fun getInstalledPlugins(): List<PluginManifest> {
        val orderMap = orderLock.withLock {
            pluginOrderList.mapIndexed { idx, id -> id to idx }.toMap()
        }
        return installedValuesSnapshot()
            .sortedBy { orderMap[it.manifest.id] ?: Int.MAX_VALUE }
            .map { it.manifest }
    }

    fun getInstalledRecords(): List<InstalledPluginRecord> {
        val orderMap = orderLock.withLock {
            pluginOrderList.mapIndexed { idx, id -> id to idx }.toMap()
        }
        return installedValuesSnapshot().sortedBy { orderMap[it.manifest.id] ?: Int.MAX_VALUE }
    }

    fun movePluginOrder(pluginId: String, moveUp: Boolean): Boolean {
        val success = orderLock.withLock {
            val index = pluginOrderList.indexOf(pluginId)
            if (index == -1) return@withLock false
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex < 0 || targetIndex >= pluginOrderList.size) return@withLock false
            pluginOrderList.removeAt(index)
            pluginOrderList.add(targetIndex, pluginId)
            savePluginOrder()
            true
        }
        if (success) {
            _pluginsUpdateCounter.value += 1
        }
        return success
    }

    fun canMovePlugin(pluginId: String, moveUp: Boolean): Boolean {
        return orderLock.withLock {
            val index = pluginOrderList.indexOf(pluginId)
            if (index == -1) return@withLock false
            if (moveUp) index > 0 else index < pluginOrderList.size - 1
        }
    }

    fun getPluginOrder(): List<String> = orderLock.withLock {
        pluginOrderList.toList()
    }

    fun applyPluginOrder(newOrder: List<String>) {
        orderLock.withLock {
            val validIds = installedPlugins.keysSnapshot().toSet()
            val cleaned = newOrder.filter { it in validIds }.toMutableList()
            for (id in validIds) {
                if (id !in cleaned) cleaned.add(id)
            }
            pluginOrderList.clear()
            pluginOrderList.addAll(cleaned)
            savePluginOrder()
        }
        _pluginsUpdateCounter.value += 1
    }

    suspend fun checkDomain(domain: String): PluginCheckResult = withContext(Dispatchers.IO) {
        val raw = domain.trim()
        if (raw.isBlank()) return@withContext PluginCheckResult(
            isAlive = false,
            defaultMessage = "Domain không được để trống",
            statusType = PluginCheckResult.StatusType.DOMAIN_EMPTY
        )
        val targetUrl = if (!raw.startsWith("http://") && !raw.startsWith("https://")) "https://$raw" else raw
        val start = currentTimeMillis()
        try {
            val resp = httpClient.head(targetUrl) {
                header("User-Agent", "Mozilla/5.0 (Linux; Android 14) JkhxPlayer/1.0")
            }
            val latency = currentTimeMillis() - start
            val code = resp.status.value
            if (resp.status.isSuccess() || code in 200..399) {
                PluginCheckResult(
                    isAlive = true,
                    defaultMessage = "Hoạt động ($code - ${latency}ms)",
                    statusType = PluginCheckResult.StatusType.DOMAIN_ACTIVE,
                    latencyMs = latency,
                    httpCode = code
                )
            } else {
                PluginCheckResult(
                    isAlive = false,
                    defaultMessage = "Lỗi HTTP $code (${latency}ms)",
                    statusType = PluginCheckResult.StatusType.DOMAIN_HTTP_ERROR,
                    latencyMs = latency,
                    httpCode = code
                )
            }
        } catch (e: Exception) {
            val latency = currentTimeMillis() - start
            PluginCheckResult(
                isAlive = false,
                defaultMessage = e.message?.take(35) ?: "Không thể kết nối (${latency}ms)",
                statusType = PluginCheckResult.StatusType.CANNOT_CONNECT,
                latencyMs = latency,
                customMessage = e.message?.take(35)
            )
        }
    }

    suspend fun checkPluginHealth(pluginId: String, testDomain: String? = null): PluginCheckResult = withContext(Dispatchers.IO) {
        val cleanTestDomain = testDomain?.trim()?.ifBlank { null }
        if (cleanTestDomain != null) {
            return@withContext checkDomain(cleanTestDomain)
        }

        try {
            val plugin = getPlugin(pluginId)
            val health = plugin?.checkHealth()
            if (health != null) {
                val isAlive = health.status == "ok"
                val latencyText = if (health.latencyMs != null) " (${health.latencyMs}ms)" else ""
                val msg = (health.message ?: if (isAlive) "Kết nối máy chủ ổn định" else "Trạng thái: ${health.status}") + latencyText
                return@withContext PluginCheckResult(
                    isAlive = isAlive,
                    defaultMessage = msg,
                    statusType = if (isAlive) PluginCheckResult.StatusType.OK else PluginCheckResult.StatusType.CUSTOM_STATUS,
                    latencyMs = health.latencyMs,
                    rawStatus = health.status,
                    customMessage = health.message
                )
            }
        } catch (e: Exception) {
            val errMsg = e.message?.take(40) ?: "Lỗi kết nối máy chủ"
            return@withContext PluginCheckResult(
                isAlive = false,
                defaultMessage = errMsg,
                statusType = PluginCheckResult.StatusType.SERVER_ERROR,
                customMessage = e.message?.take(40)
            )
        }

        val record = installedPlugins[pluginId]
        val activeDomain = record?.customDomain ?: record?.manifest?.defaultDomain
        if (!activeDomain.isNullOrBlank()) {
            return@withContext checkDomain(activeDomain)
        }

        PluginCheckResult(
            isAlive = false,
            defaultMessage = "Chưa cấu hình domain",
            statusType = PluginCheckResult.StatusType.NO_DOMAIN_CONFIGURED
        )
    }

    fun isPluginInstalled(pluginId: String): Boolean = installedPlugins[pluginId] != null

    fun isPluginEnabled(pluginId: String): Boolean = installedPlugins[pluginId]?.isEnabled == true

    fun getInstalledVersion(pluginId: String): String? = installedPlugins[pluginId]?.manifest?.version

    suspend fun getPluginSettings(pluginId: String): List<PluginSettingItem>? = withContext(Dispatchers.IO) {
        val plugin = getPlugin(pluginId) ?: return@withContext null
        val items = plugin.getSettings() ?: return@withContext null
        items.map { item ->
            val savedVal = getPluginSetting(pluginId, item.key)
            item.copy(currentValue = savedVal ?: item.defaultValue)
        }
    }

    fun getPluginSetting(pluginId: String, key: String): String? =
        (runtime as? QuickJsRuntime)?.storage?.get(pluginId, key)

    fun setPluginSetting(pluginId: String, key: String, value: String) {
        (runtime as? QuickJsRuntime)?.storage?.set(pluginId, key, value)
        _pluginsUpdateCounter.value += 1
    }

    fun isAdultProvider(pluginId: String): Boolean {
        val lowerId = pluginId.lowercase()
        val record = installedPlugins[pluginId] ?: installedPlugins[lowerId]
        if (record != null) {
            val m = record.manifest
            if (m.isAdult || m.categoryType == "adult" || m.types.any { it.equals("adult", ignoreCase = true) } || m.supportedTypes.any { it.equals("adult", ignoreCase = true) }) {
                return true
            }
        }
        return knownAdultPluginIds[pluginId] == true || knownAdultPluginIds[lowerId] == true
    }

    fun isComicProvider(pluginId: String): Boolean {
        val lowerId = pluginId.lowercase()
        val record = installedPlugins[pluginId] ?: installedPlugins[lowerId]
        if (record != null) {
            val m = record.manifest
            if (m.isComic || m.categoryType == "comic" || m.types.any { it.equals("comic", ignoreCase = true) } || m.supportedTypes.any { it.equals("comic", ignoreCase = true) }) {
                return true
            }
        }
        return knownComicPluginIds[pluginId] == true || knownComicPluginIds[lowerId] == true
    }

    fun isNovelProvider(pluginId: String): Boolean {
        val lowerId = pluginId.lowercase()
        val record = installedPlugins[pluginId] ?: installedPlugins[lowerId]
        if (record != null) {
            val m = record.manifest
            if (m.isNovel || m.categoryType == "novel" || m.types.any { it.equals("novel", ignoreCase = true) } || m.supportedTypes.any { it.equals("novel", ignoreCase = true) }) {
                return true
            }
        }
        return knownNovelPluginIds[pluginId] == true || knownNovelPluginIds[lowerId] == true
    }

    fun isLiveProvider(pluginId: String): Boolean {
        val lowerId = pluginId.lowercase()
        val record = installedPlugins[pluginId] ?: installedPlugins[lowerId]
        if (record != null) {
            val m = record.manifest
            if (m.isLive || m.categoryType == "live" || m.types.any { it.equals("live", ignoreCase = true) } || m.supportedTypes.any { it.equals("live", ignoreCase = true) }) {
                return true
            }
        }
        return knownLivePluginIds[pluginId] == true || knownLivePluginIds[lowerId] == true
    }

    fun isProviderVisible(
        pluginId: String,
        isAdultEnabled: Boolean,
        isComicEnabled: Boolean,
        isNovelEnabled: Boolean,
        isLiveEnabled: Boolean
    ): Boolean {
        if (!isAdultEnabled && isAdultProvider(pluginId)) return false
        if (!isComicEnabled && isComicProvider(pluginId)) return false
        if (!isNovelEnabled && isNovelProvider(pluginId)) return false
        if (!isLiveEnabled && isLiveProvider(pluginId)) return false
        return true
    }

    fun isProviderAvailable(
        pluginId: String,
        isAdultEnabled: Boolean,
        isComicEnabled: Boolean,
        isNovelEnabled: Boolean,
        isLiveEnabled: Boolean
    ): Boolean = isProviderVisible(pluginId, isAdultEnabled, isComicEnabled, isNovelEnabled, isLiveEnabled)

    fun isMovieTvProvider(pluginId: String): Boolean {
        val record = installedPlugins[pluginId] ?: installedPlugins[pluginId.lowercase()] ?: return false
        val m = record.manifest
        if (m.isStremioAddon && !m.hasCatalogs) return false
        if (m.isAdult || m.isComic || m.isNovel || m.isLive) return false
        val effectiveTypes = m.types.ifEmpty { m.supportedTypes }
        val hasDisallowed = effectiveTypes.any {
            it.equals("adult", ignoreCase = true) ||
                it.equals("comic", ignoreCase = true) ||
                it.equals("novel", ignoreCase = true) ||
                it.equals("live", ignoreCase = true)
        }
        if (hasDisallowed) return false
        val hasMovieTv = effectiveTypes.any {
            it.equals("movie", ignoreCase = true) || it.equals("tv", ignoreCase = true)
        }
        return hasMovieTv || effectiveTypes.isEmpty()
    }

    suspend fun getMovieTvPlugins(): List<LoadedPlugin> = withContext(Dispatchers.IO) {
        val records = installedValuesSnapshot().filter { it.isEnabled && isMovieTvProvider(it.manifest.id) }
        records.mapNotNull { getPlugin(it.manifest.id) }
    }

    fun getEnabledPlugins(
        includeAdult: Boolean = true,
        includeComic: Boolean = true,
        includeNovel: Boolean = true,
        includeLive: Boolean = true
    ): List<LoadedPlugin> {
        val orderMap = orderLock.withLock {
            pluginOrderList.mapIndexed { idx, id -> id to idx }.toMap()
        }
        return installedValuesSnapshot()
            .filter {
                it.isEnabled &&
                    (includeAdult || (!it.manifest.isAdult && !isAdultProvider(it.manifest.id))) &&
                    (includeComic || (!it.manifest.isComic && !isComicProvider(it.manifest.id))) &&
                    (includeNovel || (!it.manifest.isNovel && it.manifest.categoryType != "novel" && !isNovelProvider(it.manifest.id))) &&
                    (includeLive || (!it.manifest.isLive && it.manifest.categoryType != "live" && !isLiveProvider(it.manifest.id)))
            }
            .sortedBy { orderMap[it.manifest.id] ?: Int.MAX_VALUE }
            .mapNotNull { loadedPlugins[it.manifest.id] }
    }

    private val builtInPlugins = PlatformSynchronizedMap<String, LoadedPlugin>()

    fun registerBuiltInPlugin(pluginId: String, plugin: LoadedPlugin) {
        builtInPlugins[pluginId] = plugin
    }

    fun registerExternalPlugin(
        manifest: PluginManifest,
        plugin: LoadedPlugin,
        isEnabled: Boolean = true
    ) {
        val record = InstalledPluginRecord(
            manifest = manifest,
            scriptPath = "",
            isEnabled = isEnabled
        )
        installedPlugins[manifest.id] = record
        loadedPlugins[manifest.id] = plugin
        orderLock.withLock {
            if (!pluginOrderList.contains(manifest.id)) {
                pluginOrderList.add(manifest.id)
                savePluginOrder()
            }
        }
        _pluginsUpdateCounter.value += 1
    }

    fun unregisterExternalPlugin(pluginId: String) {
        installedPlugins.remove(pluginId)
        loadedPlugins.remove(pluginId)
        orderLock.withLock {
            if (pluginOrderList.remove(pluginId)) {
                savePluginOrder()
            }
        }
        _pluginsUpdateCounter.value += 1
    }

    fun setExternalPluginEnabled(pluginId: String, enabled: Boolean) {
        installedPlugins[pluginId]?.let { rec ->
            rec.isEnabled = enabled
            _pluginsUpdateCounter.value += 1
        }
    }

    fun getBuiltInPlugin(pluginId: String): LoadedPlugin? = builtInPlugins[pluginId]

    suspend fun getPlugin(pluginId: String): LoadedPlugin? = withContext(Dispatchers.IO) {
        builtInPlugins[pluginId]?.let { return@withContext it }
        val record = installedPlugins[pluginId] ?: return@withContext null
        if (!record.isEnabled) return@withContext null

        loadedPlugins[pluginId]?.let { return@withContext it }

        mutex.withLock {
            loadedPlugins[pluginId]?.let { return@withLock it }
            if (record.manifest.isStremioAddon) {
                val addonUrl = record.manifest.repoUrl ?: ""
                val entity = stremioAddonDao?.getAddonByUrl(addonUrl)
                if (entity != null) {
                    try {
                        val sManifest = json.decodeFromString<StremioManifest>(entity.manifestJson)
                        val wrapper = StremioPluginWrapper(
                            manifest = sManifest,
                            manifestUrl = entity.url,
                            client = stremioClient,
                            activeStreamAddonsProvider = { getActiveStreamAddons() }
                        )
                        loadedPlugins[pluginId] = wrapper
                        return@withLock wrapper
                    } catch (e: Exception) {
                        println("[PluginManager] Failed to auto-load Stremio addon $pluginId: ${e.message}")
                    }
                }
            } else {
                val scriptText = PluginFileStore.readText(record.scriptPath)
                if (scriptText != null) {
                    try {
                        val loaded = runtime.loadPlugin(record.manifest, scriptText)
                        loadedPlugins[pluginId] = loaded
                        return@withLock loaded
                    } catch (e: Exception) {
                        println("[PluginManager] Failed to auto-load plugin $pluginId: ${e.message}")
                    }
                }
            }
            null
        }
    }

    fun getPluginName(pluginId: String): String {
        builtInPlugins[pluginId]?.let { return it.name }
        return installedPlugins[pluginId]?.manifest?.name ?: pluginId
    }

    fun searchAll(
        keyword: String,
        page: Int = 1,
        includeAdult: Boolean = true,
        includeComic: Boolean = true,
        includeNovel: Boolean = true,
        includeLive: Boolean = true
    ): Flow<List<MovieItem>> = channelFlow {
        val orderMap = orderLock.withLock {
            pluginOrderList.mapIndexed { idx, id -> id to idx }.toMap()
        }
        val records = installedValuesSnapshot()
            .filter {
                it.isEnabled &&
                    (includeAdult || (!it.manifest.isAdult && !isAdultProvider(it.manifest.id))) &&
                    (includeComic || (!it.manifest.isComic && !isComicProvider(it.manifest.id))) &&
                    (includeNovel || (!it.manifest.isNovel && it.manifest.categoryType != "novel" && !isNovelProvider(it.manifest.id))) &&
                    (includeLive || (!it.manifest.isLive && it.manifest.categoryType != "live" && !isLiveProvider(it.manifest.id)))
            }
            .sortedBy { orderMap[it.manifest.id] ?: Int.MAX_VALUE }

        records.forEach { record ->
            launch {
                try {
                    val plugin = getPlugin(record.manifest.id) ?: return@launch
                    withTimeout(15000L) {
                        val items = plugin.search(keyword, page).items
                        val validItems = items.mapNotNull { item ->
                            val effectiveItem = if (item.providerId.isNullOrBlank()) item.copy(providerId = plugin.id) else item
                            val pid = effectiveItem.providerId ?: plugin.id
                            val visible = (includeAdult || !isAdultProvider(pid)) &&
                                (includeComic || !isComicProvider(pid)) &&
                                (includeNovel || !isNovelProvider(pid)) &&
                                (includeLive || !isLiveProvider(pid))
                            if (visible) effectiveItem else null
                        }
                        if (validItems.isNotEmpty()) {
                            send(validItems)
                        }
                    }
                } catch (e: Exception) {
                    println("[SearchAll] Plugin ${record.manifest.id} error: ${e.message}")
                }
            }
        }
    }

    fun getHomeFeed(): Flow<HomeSection> = flow {
        val enabled = getEnabledPlugins()
        coroutineScope {
            val deferreds = enabled.map { plugin ->
                async {
                    try {
                        withTimeout(30000L) {
                            val homeResult = plugin.getHome()
                            homeResult.sections.map { sec ->
                                sec.copy(items = sec.items.map { item ->
                                    if (item.providerId.isNullOrBlank()) item.copy(providerId = plugin.id) else item
                                })
                            }
                        }
                    } catch (e: Exception) {
                        println("[HomeFeed] Plugin ${plugin.id} error: ${e.message}")
                        emptyList()
                    }
                }
            }

            for (def in deferreds) {
                val sections = def.await()
                for (sec in sections) {
                    if (sec.items.isNotEmpty()) {
                        emit(sec)
                    }
                }
            }
        }
    }

    // ==================== STREMIO ADDONS MANAGEMENT ====================

    suspend fun getStremioAddons(): List<StremioAddonEntity> = withContext(Dispatchers.IO) {
        stremioAddonDao?.getAllAddonsSync() ?: emptyList()
    }

    fun getActiveStreamAddons(): List<Pair<String, StremioManifest>> {
        val result = mutableListOf<Pair<String, StremioManifest>>()
        for (plugin in loadedValuesSnapshot()) {
            if (plugin is StremioPluginWrapper && plugin.manifest.hasResource("stream")) {
                result.add(Pair(plugin.manifestUrl, plugin.manifest))
            }
        }
        return result
    }

    fun getActiveSubtitleAddons(): List<Pair<String, StremioManifest>> {
        val result = mutableListOf<Pair<String, StremioManifest>>()
        for (plugin in loadedValuesSnapshot()) {
            if (plugin is StremioPluginWrapper && plugin.manifest.hasResource("subtitles")) {
                result.add(Pair(plugin.manifestUrl, plugin.manifest))
            }
        }
        return result
    }

    fun getStremioClient(): StremioBridgeClient = stremioClient

    suspend fun installStremioAddon(
        rawUrl: String,
        addedAt: Long? = null,
        cachedManifestJson: String? = null
    ): StremioAddonEntity = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalizedUrl = StremioBridgeClient.normalizeManifestUrl(rawUrl)
            val (manifest, rawManifestJson) = if (!cachedManifestJson.isNullOrBlank()) {
                try {
                    json.decodeFromString<StremioManifest>(cachedManifestJson) to cachedManifestJson
                } catch (_: Exception) {
                    stremioClient.fetchManifestWithRaw(normalizedUrl)
                }
            } else {
                stremioClient.fetchManifestWithRaw(normalizedUrl)
            }
            val pluginId = StremioPluginWrapper.makePluginId(manifest.id)

            val existingAddon = stremioAddonDao?.getAddonByUrl(normalizedUrl)
            val effectiveAddedAt = when {
                addedAt != null && addedAt > 0L -> addedAt
                existingAddon != null && existingAddon.addedAt > 0L -> existingAddon.addedAt
                else -> currentTimeMillis()
            }
            val entity = StremioAddonEntity(
                url = normalizedUrl,
                id = manifest.id,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                iconUrl = manifest.effectiveIconUrl,
                manifestJson = rawManifestJson,
                isEnabled = true,
                orderIndex = installedPlugins.size,
                addedAt = effectiveAddedAt
            )
            stremioAddonDao?.insert(entity)

            val virtualScriptPath = PluginFileStore.joinPath(pluginsDirPath, "$pluginId/manifest.json")
            val pluginManifest = PluginManifest(
                id = pluginId,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                iconUrl = manifest.effectiveIconUrl,
                logo = manifest.effectiveIconUrl,
                repoUrl = normalizedUrl,
                types = manifest.types.ifEmpty { listOf("movie", "series") },
                isStremioAddon = true,
                hasCatalogs = manifest.catalogs.isNotEmpty(),
                enabled = true
            )
            val record = InstalledPluginRecord(
                manifest = pluginManifest,
                scriptPath = virtualScriptPath,
                isEnabled = true,
                customDomain = null
            )
            installedPlugins[pluginId] = record

            val wrapper = StremioPluginWrapper(
                manifest = manifest,
                manifestUrl = normalizedUrl,
                client = stremioClient,
                activeStreamAddonsProvider = { getActiveStreamAddons() }
            )
            loadedPlugins.remove(pluginId)?.close()
            loadedPlugins[pluginId] = wrapper

            orderLock.withLock {
                if (pluginId !in pluginOrderList) {
                    pluginOrderList.add(pluginId)
                    savePluginOrder()
                }
            }

            _pluginsUpdateCounter.value += 1
            entity
        }
    }

    suspend fun removeStremioAddon(url: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalizedUrl = StremioBridgeClient.normalizeManifestUrl(url)
            val entity = stremioAddonDao?.getAddonByUrl(normalizedUrl) ?: stremioAddonDao?.getAddonByUrl(url) ?: return@withLock
            val pluginId = StremioPluginWrapper.makePluginId(entity.id)

            stremioAddonDao?.delete(entity.url)
            if (entity.url != normalizedUrl) {
                stremioAddonDao?.delete(normalizedUrl)
            }
            loadedPlugins.remove(pluginId)?.close()
            installedPlugins.remove(pluginId)

            orderLock.withLock {
                pluginOrderList.remove(pluginId)
                savePluginOrder()
            }

            _pluginsUpdateCounter.value += 1
        }
    }

    suspend fun toggleStremioAddon(url: String, isEnabled: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalizedUrl = StremioBridgeClient.normalizeManifestUrl(url)
            val entity = stremioAddonDao?.getAddonByUrl(normalizedUrl) ?: return@withLock
            val pluginId = StremioPluginWrapper.makePluginId(entity.id)

            stremioAddonDao.setEnabled(normalizedUrl, isEnabled)
            installedPlugins[pluginId]?.let {
                it.isEnabled = isEnabled
                it.manifest = it.manifest.copy(enabled = isEnabled)
            }

            if (isEnabled) {
                try {
                    val sManifest = json.decodeFromString<StremioManifest>(entity.manifestJson)
                    val wrapper = StremioPluginWrapper(
                        manifest = sManifest,
                        manifestUrl = normalizedUrl,
                        client = stremioClient,
                        activeStreamAddonsProvider = { getActiveStreamAddons() }
                    )
                    loadedPlugins[pluginId] = wrapper
                } catch (e: Exception) {
                    println("[PluginManager] Failed to reload Stremio addon on toggle: ${e.message}")
                }
            } else {
                loadedPlugins.remove(pluginId)?.close()
            }

            _pluginsUpdateCounter.value += 1
        }
    }

    suspend fun updateStremioAddonManifest(url: String, rawManifest: String) = withContext(Dispatchers.IO) {
        val normalizedUrl = StremioBridgeClient.normalizeManifestUrl(url)
        val entity = stremioAddonDao?.getAddonByUrl(normalizedUrl) ?: return@withContext
        stremioAddonDao?.insert(entity.copy(manifestJson = rawManifest))
    }

    suspend fun moveStremioAddonOrder(url: String, moveUp: Boolean): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dao = stremioAddonDao ?: return@withLock false
            val normalizedUrl = StremioBridgeClient.normalizeManifestUrl(url)
            val addons = dao.getAllAddonsSync().toMutableList()
            val index = addons.indexOfFirst {
                it.url == normalizedUrl || it.url == url
            }
            if (index == -1) return@withLock false
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex < 0 || targetIndex >= addons.size) return@withLock false

            val item = addons.removeAt(index)
            addons.add(targetIndex, item)

            for (i in addons.indices) {
                val current = addons[i]
                if (current.orderIndex != i) {
                    dao.insert(current.copy(orderIndex = i))
                }
            }

            val pluginId = StremioPluginWrapper.makePluginId(item.id)
            orderLock.withLock {
                val pIdx = pluginOrderList.indexOf(pluginId)
                if (pIdx != -1) {
                    val pTargetIdx = if (moveUp) pIdx - 1 else pIdx + 1
                    if (pTargetIdx in pluginOrderList.indices) {
                        pluginOrderList.removeAt(pIdx)
                        pluginOrderList.add(pTargetIdx, pluginId)
                        savePluginOrder()
                    }
                }
            }

            _pluginsUpdateCounter.value += 1
            true
        }
    }

    override fun close() {
        for (plugin in loadedValuesSnapshot()) {
            try {
                plugin.close()
            } catch (_: Exception) {}
        }
        loadedPlugins.clear()
        runtime.close()
    }

    private fun installedValuesSnapshot(): List<InstalledPluginRecord> =
        installedPlugins.keysSnapshot().mapNotNull { installedPlugins[it] }

    private fun loadedValuesSnapshot(): List<LoadedPlugin> =
        loadedPlugins.keysSnapshot().mapNotNull { loadedPlugins[it] }
}

data class PluginCheckResult(
    val isAlive: Boolean,
    val defaultMessage: String,
    val statusType: StatusType = StatusType.OK,
    val latencyMs: Long? = null,
    val httpCode: Int? = null,
    val rawStatus: String? = null,
    val customMessage: String? = null
) {
    enum class StatusType {
        OK,
        CUSTOM_STATUS,
        DOMAIN_ACTIVE,
        DOMAIN_HTTP_ERROR,
        DOMAIN_EMPTY,
        CANNOT_CONNECT,
        NO_DOMAIN_CONFIGURED,
        SERVER_ERROR
    }
}
