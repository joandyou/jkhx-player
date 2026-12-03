package com.jkhx.player.shared.sync

import com.jkhx.player.core.database.AppDatabase
import com.jkhx.player.core.database.entity.FavoriteEntity
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.database.entity.PlaybackProgressEntity
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.encodeUrlComponent
import com.jkhx.player.plugin.manager.PluginManager
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SharedGoogleDriveSyncService(
    private val httpClient: HttpClient
) {
    private val syncFileName = "jkhx_sync_data.json"
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    suspend fun refreshAccessToken(clientId: String, refreshToken: String): String? = withContext(Dispatchers.IO) {
        if (clientId.isBlank() || refreshToken.isBlank()) return@withContext null
        runCatching {
            val form = "client_id=${encodeUrlComponent(clientId.trim())}" +
                "&refresh_token=${encodeUrlComponent(refreshToken.trim())}" +
                "&grant_type=refresh_token"
            val resp = httpClient.post("https://oauth2.googleapis.com/token") {
                contentType(ContentType.Application.FormUrlEncoded)
                setBody(form)
            }
            if (!resp.status.isSuccess()) return@withContext null
            val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
            root["access_token"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }

    private suspend fun findSyncFileId(token: String): Pair<Int, String?> {
        val q = encodeUrlComponent("name='$syncFileName' and trashed=false")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&fields=files(id,name,modifiedTime)"
        val resp = httpClient.get(url) {
            header("Authorization", "Bearer $token")
        }
        if (resp.status == HttpStatusCode.Unauthorized) return 401 to null
        if (!resp.status.isSuccess()) return resp.status.value to null
        val root = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        val firstId = root["files"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
        return 200 to firstId
    }

    private suspend fun downloadSyncData(token: String, fileId: String): JkhxSyncPayload? {
        val resp = httpClient.get("https://www.googleapis.com/drive/v3/files/$fileId?alt=media") {
            header("Authorization", "Bearer $token")
        }
        if (!resp.status.isSuccess()) return null
        return runCatching { json.decodeFromString<JkhxSyncPayload>(resp.bodyAsText()) }.getOrNull()
    }

    private suspend fun uploadNewSyncData(token: String, payload: JkhxSyncPayload): Boolean {
        val metadata = """{"name":"$syncFileName","parents":["appDataFolder"]}"""
        val payloadJson = json.encodeToString(JkhxSyncPayload.serializer(), payload)
        val boundary = "jkhx_sync_boundary_7f3a9"
        val body = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata).append("\r\n")
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(payloadJson).append("\r\n")
            append("--$boundary--")
        }
        val resp = httpClient.post("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart") {
            header("Authorization", "Bearer $token")
            header("Content-Type", "multipart/related; boundary=$boundary")
            setBody(body)
        }
        return resp.status.isSuccess()
    }

    private suspend fun updateSyncData(token: String, fileId: String, payload: JkhxSyncPayload): Boolean {
        val payloadJson = json.encodeToString(JkhxSyncPayload.serializer(), payload)
        val resp = httpClient.patch("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media") {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(payloadJson)
        }
        return resp.status.isSuccess()
    }

    suspend fun syncNow(
        database: AppDatabase?,
        pluginManager: PluginManager,
        clientId: String,
        accessToken: String,
        refreshToken: String,
        onTokenRefreshed: (String) -> Unit
    ): SyncResultSummary = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() && refreshToken.isBlank()) {
            return@withContext SyncResultSummary(false, "Not signed in")
        }
        var activeToken = accessToken
        var (status, fileId) = if (activeToken.isNotBlank()) findSyncFileId(activeToken) else (401 to null)
        if (status == 401) {
            val refreshed = refreshAccessToken(clientId, refreshToken)
                ?: return@withContext SyncResultSummary(false, "Google session expired. Please sign in again.")
            activeToken = refreshed
            onTokenRefreshed(refreshed)
            val retry = findSyncFileId(activeToken)
            status = retry.first
            fileId = retry.second
        }
        if (status != 200) {
            return@withContext SyncResultSummary(false, "Google Drive error HTTP $status")
        }

        val remote = fileId?.let { downloadSyncData(activeToken, it) }

        val historyDao = database?.historyDao()
        val favoriteDao = database?.favoriteDao()
        val progressDao = database?.playbackProgressDao()

        val localHistory = historyDao?.getAllHistorySync().orEmpty()
        val localFavorites = favoriteDao?.getAllFavoritesSync().orEmpty()
        val localProgress = progressDao?.getAllProgressSync().orEmpty()
        val localRepos = pluginManager.getRepositories()
        val localAddons = pluginManager.getStremioAddons()
        val localPlugins = pluginManager.getInstalledRecords()

        // Merge History (keep latest updatedAt, respect remote deletions)
        val mergedHistoryMap = linkedMapOf<String, SyncHistoryItem>()
        remote?.history?.forEach { mergedHistoryMap[it.id] = it }
        localHistory.forEach { lh ->
            val deletedAt = remote?.deletedHistory?.get(lh.id) ?: 0L
            val clearedAt = remote?.historyClearedAt ?: 0L
            if (lh.updatedAt <= maxOf(deletedAt, clearedAt)) return@forEach
            val existing = mergedHistoryMap[lh.id]
            if (existing == null || lh.updatedAt >= existing.updatedAt) {
                mergedHistoryMap[lh.id] = SyncHistoryItem(
                    id = lh.id,
                    providerId = lh.providerId,
                    movieSlug = lh.movieSlug,
                    movieName = lh.movieName,
                    thumbUrl = lh.thumbUrl,
                    lastEpisodeId = lh.lastEpisodeId,
                    lastEpisodeName = lh.lastEpisodeName,
                    positionMs = lh.positionMs,
                    durationMs = lh.durationMs,
                    updatedAt = lh.updatedAt
                )
            }
        }

        // Merge Favorites
        val mergedFavoritesMap = linkedMapOf<String, SyncFavoriteItem>()
        remote?.favorites?.forEach { mergedFavoritesMap[it.id] = it }
        localFavorites.forEach { lf ->
            val deletedAt = remote?.deletedFavorites?.get(lf.id) ?: 0L
            val clearedAt = remote?.favoritesClearedAt ?: 0L
            if (lf.addedAt <= maxOf(deletedAt, clearedAt)) return@forEach
            val existing = mergedFavoritesMap[lf.id]
            if (existing == null || lf.addedAt >= existing.addedAt) {
                mergedFavoritesMap[lf.id] = SyncFavoriteItem(
                    id = lf.id,
                    providerId = lf.providerId,
                    movieSlug = lf.movieSlug,
                    movieName = lf.movieName,
                    thumbUrl = lf.thumbUrl,
                    addedAt = lf.addedAt
                )
            }
        }

        // Merge Playback Progress
        val mergedProgressMap = linkedMapOf<String, SyncProgressItem>()
        remote?.progress?.forEach { mergedProgressMap[it.id] = it }
        localProgress.forEach { lp ->
            val existing = mergedProgressMap[lp.id]
            if (existing == null || lp.updatedAt >= existing.updatedAt) {
                mergedProgressMap[lp.id] = SyncProgressItem(
                    id = lp.id,
                    providerId = lp.providerId,
                    movieSlug = lp.movieSlug,
                    episodeId = lp.episodeId,
                    positionMs = lp.positionMs,
                    durationMs = lp.durationMs,
                    updatedAt = lp.updatedAt
                )
            }
        }

        // Write merged items to local Room DB
        historyDao?.upsertAll(
            mergedHistoryMap.values.map {
                HistoryEntity(
                    id = it.id,
                    providerId = it.providerId,
                    movieSlug = it.movieSlug,
                    movieName = it.movieName,
                    thumbUrl = it.thumbUrl,
                    lastEpisodeId = it.lastEpisodeId,
                    lastEpisodeName = it.lastEpisodeName,
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    updatedAt = it.updatedAt
                )
            }
        )
        favoriteDao?.insertAll(
            mergedFavoritesMap.values.map {
                FavoriteEntity(
                    id = it.id,
                    providerId = it.providerId,
                    movieSlug = it.movieSlug,
                    movieName = it.movieName,
                    thumbUrl = it.thumbUrl,
                    addedAt = it.addedAt
                )
            }
        )
        progressDao?.saveProgressAll(
            mergedProgressMap.values.map {
                PlaybackProgressEntity(
                    id = it.id,
                    providerId = it.providerId,
                    movieSlug = it.movieSlug,
                    episodeId = it.episodeId,
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    updatedAt = it.updatedAt
                )
            }
        )

        // Import new Repositories & Stremio Addons from remote
        val localRepoUrls = localRepos.map { it.url }.toSet()
        remote?.repositories?.forEach { r ->
            if (r.url !in localRepoUrls) {
                runCatching { pluginManager.addRepository(r.url, r.addedAt.takeIf { it > 0L }) }
            }
        }
        val localAddonUrls = localAddons.map { it.url }.toSet()
        remote?.stremioAddons?.forEach { sa ->
            if (sa.url !in localAddonUrls) {
                runCatching {
                    pluginManager.installStremioAddon(
                        rawUrl = sa.url,
                        addedAt = sa.addedAt.takeIf { it > 0L },
                        cachedManifestJson = sa.manifestJson
                    )
                }
            }
        }

        val mergedRepos = (localRepos.map { SyncRepositoryItem(it.url, it.name, it.addedAt) } +
            remote?.repositories.orEmpty()).distinctBy { it.url }
        val mergedAddons = (localAddons.map {
            SyncStremioAddonItem(
                url = it.url,
                id = it.id,
                name = it.name,
                version = it.version,
                description = it.description,
                iconUrl = it.iconUrl,
                manifestJson = it.manifestJson,
                isEnabled = it.isEnabled,
                orderIndex = it.orderIndex,
                addedAt = it.addedAt
            )
        } + remote?.stremioAddons.orEmpty()).distinctBy { it.url }
        val mergedPlugins = (localPlugins.map {
            SyncPluginItem(
                id = it.manifest.id,
                name = it.manifest.name,
                version = it.manifest.version,
                repoUrl = it.manifest.repoUrl,
                customDomain = it.customDomain,
                isEnabled = it.isEnabled
            )
        } + remote?.installedPlugins.orEmpty()).distinctBy { it.id }

        val mergedPayload = JkhxSyncPayload(
            version = 1,
            updatedAt = currentTimeMillis(),
            deviceName = LogPlatform.platformName(),
            repositories = mergedRepos,
            installedPlugins = mergedPlugins,
            stremioAddons = mergedAddons,
            pluginOrder = pluginManager.getPluginOrder().ifEmpty { remote?.pluginOrder.orEmpty() },
            favorites = mergedFavoritesMap.values.toList(),
            history = mergedHistoryMap.values.toList(),
            progress = mergedProgressMap.values.toList(),
            deletedFavorites = remote?.deletedFavorites.orEmpty(),
            deletedHistory = remote?.deletedHistory.orEmpty(),
            deletedPlugins = remote?.deletedPlugins.orEmpty(),
            deletedRepositories = remote?.deletedRepositories.orEmpty(),
            deletedStremioAddons = remote?.deletedStremioAddons.orEmpty(),
            historyClearedAt = remote?.historyClearedAt ?: 0L,
            favoritesClearedAt = remote?.favoritesClearedAt ?: 0L
        )

        val uploaded = if (fileId != null) {
            updateSyncData(activeToken, fileId, mergedPayload)
        } else {
            uploadNewSyncData(activeToken, mergedPayload)
        }

        JkhxLogger.info("App", "Google Drive sync completed (uploaded=$uploaded, history=${mergedHistoryMap.size}, fav=${mergedFavoritesMap.size})")
        if (uploaded) {
            SyncResultSummary(true, "Synced (${mergedHistoryMap.size} history, ${mergedFavoritesMap.size} favorites)")
        } else {
            SyncResultSummary(false, "Failed to upload sync file to Google Drive")
        }
    }
}
