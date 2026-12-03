package com.jkhx.player.shared.logging

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSLocale
import platform.Foundation.NSLock
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataUsingEncoding
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.seekToEndOfFile
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeData
import platform.UIKit.UIDevice
import platform.posix.AF_INET
import platform.posix.SOCK_DGRAM
import platform.posix.abort
import platform.posix.close
import platform.posix.sendto
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import kotlin.experimental.ExperimentalNativeApi

@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
actual object LogPlatform {
    private val formatter: NSDateFormatter by lazy {
        NSDateFormatter().apply {
            locale = NSLocale("en_US_POSIX")
            dateFormat = "yyyy-MM-dd HH:mm:ss.SSS"
        }
    }

    actual fun platformName(): String {
        val device = UIDevice.currentDevice
        return "${device.systemName} ${device.systemVersion} (${device.model})"
    }

    actual fun currentTimestamp(): String = formatter.stringFromDate(NSDate())

    actual fun logsDirectoryPath(): String {
        val docs = NSSearchPathForDirectoriesInDomains(
            NSDocumentDirectory,
            NSUserDomainMask,
            true
        ).firstOrNull() as? String ?: "/tmp"
        val logsDir = "$docs/jkhx_logs"
        NSFileManager.defaultManager.createDirectoryAtPath(
            logsDir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null
        )
        return logsDir
    }

    actual fun readTextFile(path: String): String? {
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        return NSString.stringWithContentsOfFile(
            path,
            encoding = NSUTF8StringEncoding,
            error = null
        )
    }

    actual fun appendLineWithRotation(
        filePath: String,
        backupPath: String,
        maxBytes: Long,
        line: String
    ) {
        val fm = NSFileManager.defaultManager
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            fm.createDirectoryAtPath(
                parent,
                withIntermediateDirectories = true,
                attributes = null,
                error = null
            )
        }

        if (fm.fileExistsAtPath(filePath)) {
            val attrs = fm.attributesOfItemAtPath(filePath, error = null)
            val size = (attrs?.get(NSFileSize) as? Number)?.toLong() ?: 0L
            if (size >= maxBytes) {
                if (fm.fileExistsAtPath(backupPath)) {
                    fm.removeItemAtPath(backupPath, error = null)
                }
                fm.moveItemAtPath(filePath, toPath = backupPath, error = null)
            }
        }

        val data: NSData = ((line + "\n") as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        if (!fm.fileExistsAtPath(filePath)) {
            fm.createFileAtPath(filePath, contents = data, attributes = null)
            return
        }

        val handle = NSFileHandle.fileHandleForWritingAtPath(filePath) ?: return
        try {
            handle.seekToEndOfFile()
            handle.writeData(data)
        } finally {
            handle.closeAndReturnError(null)
        }
    }

    actual fun deleteFile(path: String) {
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(path)) {
            fm.removeItemAtPath(path, error = null)
        }
    }

    private val udpLock = NSLock()
    private var persistentUdpSocket: Int = -1

    actual fun sendLanUdpLog(host: String, port: Int, payload: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty() || port !in 1..65535) return false
        val ipv4Addr = parseIpv4NetworkOrder(trimmed) ?: return false
        val normalizedPayload = if (payload.endsWith("\n")) payload else "$payload\n"
        val bytes = normalizedPayload.encodeToByteArray()
        if (bytes.isEmpty()) return true

        udpLock.lock()
        return try {
            if (persistentUdpSocket < 0) {
                persistentUdpSocket = socket(AF_INET, SOCK_DGRAM, 0)
            }
            val sock = persistentUdpSocket
            if (sock < 0) return false

            memScoped {
                val addr = alloc<sockaddr_in>()
                addr.sin_len = sizeOf<sockaddr_in>().convert()
                addr.sin_family = AF_INET.convert()
                val netPort = ((port and 0xFF) shl 8) or ((port shr 8) and 0xFF)
                addr.sin_port = netPort.toUShort()
                addr.sin_addr.s_addr = ipv4Addr
                bytes.usePinned { pinned ->
                    val sent = sendto(
                        sock,
                        pinned.addressOf(0),
                        bytes.size.convert(),
                        0,
                        addr.ptr.reinterpret<sockaddr>(),
                        sizeOf<sockaddr_in>().convert()
                    )
                    if (sent < 0) {
                        close(sock)
                        persistentUdpSocket = -1
                        false
                    } else {
                        true
                    }
                }
            }
        } finally {
            udpLock.unlock()
        }
    }

    actual fun triggerTestNativeCrash() {
        abort()
    }

    private fun parseIpv4NetworkOrder(ip: String): UInt? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val value = parts[i].toIntOrNull() ?: return null
            if (value !in 0..255) return null
            octets[i] = value
        }
        return (octets[0].toUInt()) or
            (octets[1].toUInt() shl 8) or
            (octets[2].toUInt() shl 16) or
            (octets[3].toUInt() shl 24)
    }
}
