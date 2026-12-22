package com.jkhx.player.plugin

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jkhx.player.MainActivity
import com.jkhx.player.R
import com.jkhx.player.plugin.cloudstream.CloudStreamManager
import com.jkhx.player.plugin.manager.PluginManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Kiểm tra nền bản cập nhật của toàn bộ plugin JSNG và CloudStream (.cs3) đã cài,
 * sau đó gửi 1 notification im lặng duy nhất ("Có N plugin bản mới").
 * Không tự động tải hoặc ghi đè plugin; chạm vào thông báo mở thẳng màn hình Plugins.
 */
object PluginUpdateNotifier {
    private const val TAG = "PluginUpdateNotifier"
    const val CHANNEL_ID = "plugin_updates"
    const val NOTIFICATION_ID = 4102
    const val EXTRA_OPEN_PLUGINS = "open_plugins"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.plugin_updates_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.plugin_updates_channel_desc)
                setShowBadge(true)
                enableVibration(false)
                setSound(null, null)
            }
            manager.createNotificationChannel(channel)
        }
    }

    suspend fun checkAndNotify(
        context: Context,
        pluginManager: PluginManager,
        cloudStreamManager: CloudStreamManager
    ) = withContext(Dispatchers.IO) {
        val outdatedNames = linkedSetOf<String>()

        // 1. Quét cập nhật plugin JSNG theo từng repository đã lưu
        runCatching {
            val installedById = pluginManager.getInstalledPlugins()
                .filter { !it.isStremioAddon && it.id != "local" }
                .associateBy { it.id }

            if (installedById.isNotEmpty()) {
                val repos = pluginManager.getRepositories()
                for (repo in repos) {
                    val repoManifest = runCatching { pluginManager.fetchRepository(repo.url) }.getOrNull() ?: continue
                    for (remote in repoManifest.allScrapers) {
                        val local = installedById[remote.id] ?: continue
                        val belongsToRepo = local.repoUrl.isNullOrBlank() ||
                            local.repoUrl.equals(repo.url, ignoreCase = true)
                        if (belongsToRepo && remote.version.isNotBlank() && local.version != remote.version) {
                            Log.i(TAG, "JSNG update found: ${local.id} (${local.version} -> ${remote.version})")
                            outdatedNames.add(local.name.ifBlank { remote.name })
                        }
                    }
                }
            }
        }

        // 2. Quét cập nhật plugin CloudStream (.cs3) theo từng repository đã lưu
        runCatching {
            val installedCs3 = cloudStreamManager.installedPlugins.value
                .associateBy { it.internalName.trim().lowercase() }

            if (installedCs3.isNotEmpty()) {
                for (repo in cloudStreamManager.repos.value) {
                    val remotePlugins = cloudStreamManager.fetchRepoPlugins(repo.url, forceRefresh = true).getOrNull()
                        ?: continue
                    for (remote in remotePlugins) {
                        val local = installedCs3[remote.internalName.trim().lowercase()] ?: continue
                        val belongsToRepo = local.repoUrl.isBlank() ||
                            local.repoUrl.equals(repo.url, ignoreCase = true)
                        if (belongsToRepo && remote.version > local.version) {
                            outdatedNames.add(local.name.ifBlank { remote.name })
                        }
                    }
                }
            }
        }

        Log.i(TAG, "Update check finished: ${outdatedNames.size} plugin(s) outdated -> $outdatedNames")
        if (outdatedNames.isNotEmpty()) {
            showUpdatesNotification(context, outdatedNames.toList())
        }
    }

    private fun showUpdatesNotification(context: Context, pluginNames: List<String>) {
        if (pluginNames.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; skipping notification for $pluginNames")
            return
        }

        ensureChannel(context)

        val contentText = pluginNames.joinToString(", ")
        val titleText = context.getString(R.string.plugin_updates_available_title, pluginNames.size)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PLUGINS, true)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pendingIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, openIntent, pendingFlags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
