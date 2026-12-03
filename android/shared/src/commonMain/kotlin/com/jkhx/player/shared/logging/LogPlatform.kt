package com.jkhx.player.shared.logging

/**
 * Platform abstraction for file logging, crash log access, and LAN UDP log streaming.
 */
expect object LogPlatform {
    fun platformName(): String
    fun currentTimestamp(): String
    fun logsDirectoryPath(): String
    fun readTextFile(path: String): String?
    fun appendLineWithRotation(
        filePath: String,
        backupPath: String,
        maxBytes: Long,
        line: String
    )
    fun deleteFile(path: String)
    fun sendLanUdpLog(host: String, port: Int, payload: String): Boolean
    fun triggerTestNativeCrash()
}
