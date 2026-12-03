package com.jkhx.player.shared.logging

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Centralized cross-platform logger with ring-buffer UI feed, rotating file persistence,
 * crash log inspection, and optional LAN UDP streaming.
 */
object JkhxLogger {
    enum class Level(val shortCode: String) {
        DEBUG("D"),
        INFO("I"),
        WARN("W"),
        ERROR("E")
    }

    data class LogEntry(
        val id: Long,
        val timestamp: String,
        val level: Level,
        val tag: String,
        val message: String
    ) {
        fun formatLine(): String = "$timestamp [${level.shortCode}][$tag] $message"
    }

    data class LanConfig(
        val enabled: Boolean = false,
        val host: String = "",
        val port: Int = 9999
    )

    private const val MAX_MEMORY_ENTRIES = 500
    private const val MAX_LOG_FILE_BYTES = 2L * 1024L * 1024L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var nextId = 1L

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private val _lanConfig = MutableStateFlow(LanConfig())
    val lanConfig: StateFlow<LanConfig> = _lanConfig.asStateFlow()

    private val _crashLog = MutableStateFlow<String?>(null)
    val crashLog: StateFlow<String?> = _crashLog.asStateFlow()

    fun primaryLogPath(): String = "${LogPlatform.logsDirectoryPath()}/jkhx.log"
    fun backupLogPath(): String = "${LogPlatform.logsDirectoryPath()}/jkhx.log.1"
    fun crashLogPath(): String = "${LogPlatform.logsDirectoryPath()}/last_crash.log"

    fun refreshCrashLog() {
        _crashLog.value = LogPlatform.readTextFile(crashLogPath())?.takeIf { it.isNotBlank() }
    }

    fun clearCrashLog() {
        LogPlatform.deleteFile(crashLogPath())
        _crashLog.value = null
        info("Crash", "Cleared previous crash log")
    }

    fun updateLanConfig(enabled: Boolean, host: String, port: Int) {
        val sanitizedPort = port.coerceIn(1, 65535)
        _lanConfig.value = LanConfig(
            enabled = enabled,
            host = host.trim(),
            port = sanitizedPort
        )
    }

    fun debug(tag: String, message: String) = log(Level.DEBUG, tag, message)
    fun info(tag: String, message: String) = log(Level.INFO, tag, message)
    fun warn(tag: String, message: String) = log(Level.WARN, tag, message)
    fun error(tag: String, message: String) = log(Level.ERROR, tag, message)

    fun log(level: Level, tag: String, message: String) {
        val entry = LogEntry(
            id = nextId++,
            timestamp = LogPlatform.currentTimestamp(),
            level = level,
            tag = tag,
            message = message
        )
        val formatted = entry.formatLine()
        println(formatted)

        val current = _entries.value
        val updated = if (current.size >= MAX_MEMORY_ENTRIES) {
            current.drop(current.size - MAX_MEMORY_ENTRIES + 1) + entry
        } else {
            current + entry
        }
        _entries.value = updated

        scope.launch {
            LogPlatform.appendLineWithRotation(
                filePath = primaryLogPath(),
                backupPath = backupLogPath(),
                maxBytes = MAX_LOG_FILE_BYTES,
                line = formatted
            )
            val lan = _lanConfig.value
            if (lan.enabled && lan.host.isNotBlank()) {
                LogPlatform.sendLanUdpLog(lan.host, lan.port, formatted)
            }
        }
    }

    fun sendLanPing(): Boolean {
        val lan = _lanConfig.value
        val line = "${LogPlatform.currentTimestamp()} [I][App] LAN UDP ping from ${LogPlatform.platformName()}"
        return LogPlatform.sendLanUdpLog(lan.host, lan.port, line)
    }

    fun clearLogs() {
        _entries.value = emptyList()
        LogPlatform.deleteFile(primaryLogPath())
        LogPlatform.deleteFile(backupLogPath())
        info("App", "Log files cleared")
    }

    fun exportLogsText(): String {
        val sb = StringBuilder()
        sb.appendLine("=== JKHX Player Diagnostics (${LogPlatform.platformName()}) ===")
        val crash = LogPlatform.readTextFile(crashLogPath())
        if (!crash.isNullOrBlank()) {
            sb.appendLine("\n--- LAST CRASH LOG ---")
            sb.appendLine(crash.trimEnd())
        }
        val fileLogs = LogPlatform.readTextFile(primaryLogPath())
        if (!fileLogs.isNullOrBlank()) {
            sb.appendLine("\n--- RUNTIME LOG ---")
            sb.appendLine(fileLogs.trimEnd())
        } else {
            sb.appendLine("\n--- MEMORY LOG ---")
            _entries.value.forEach { sb.appendLine(it.formatLine()) }
        }
        return sb.toString()
    }
}
