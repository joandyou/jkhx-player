package com.jkhx.player.shared.logging

import android.os.Build
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

actual object LogPlatform {
    private val lock = Any()
    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    actual fun platformName(): String = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"

    actual fun currentTimestamp(): String = dateFormat.get()?.format(Date()) ?: ""

    actual fun logsDirectoryPath(): String {
        val dir = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "jkhx_logs")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir.absolutePath
    }

    actual fun readTextFile(path: String): String? {
        return runCatching {
            val file = File(path)
            if (file.exists() && file.isFile) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    actual fun appendLineWithRotation(
        filePath: String,
        backupPath: String,
        maxBytes: Long,
        line: String
    ) {
        synchronized(lock) {
            runCatching {
                val target = File(filePath)
                target.parentFile?.mkdirs()
                if (target.exists() && target.length() >= maxBytes) {
                    val backup = File(backupPath)
                    if (backup.exists()) backup.delete()
                    target.renameTo(backup)
                }
                target.appendText(line + "\n", Charsets.UTF_8)
            }
        }
    }

    actual fun deleteFile(path: String) {
        synchronized(lock) {
            runCatching { File(path).delete() }
        }
    }

    actual fun sendLanUdpLog(host: String, port: Int, payload: String): Boolean {
        if (host.isBlank() || port !in 1..65535) return false
        return runCatching {
            val bytes = payload.toByteArray(Charsets.UTF_8)
            val address = InetAddress.getByName(host.trim())
            DatagramSocket().use { socket ->
                socket.send(DatagramPacket(bytes, bytes.size, address, port))
            }
            true
        }.getOrDefault(false)
    }

    actual fun triggerTestNativeCrash() {
        error("Controlled Phase 0 test crash triggered on Android")
    }
}
