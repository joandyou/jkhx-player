package com.jkhx.player.shared

import androidx.compose.ui.window.ComposeUIViewController
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import com.jkhx.player.shared.ui.Phase0DiagnosticsApp
import platform.UIKit.UIViewController

fun MainViewController(
    appVersion: String,
    onShareLogs: (String) -> Unit
): UIViewController = ComposeUIViewController {
    Phase0DiagnosticsApp(
        appVersion = appVersion,
        onShareLogs = onShareLogs
    )
}

fun crashLogFilePath(): String = "${LogPlatform.logsDirectoryPath()}/last_crash.log"

fun logFromSwift(level: String, tag: String, message: String) {
    val mapped = when (level.uppercase()) {
        "DEBUG", "D" -> JkhxLogger.Level.DEBUG
        "WARN", "W" -> JkhxLogger.Level.WARN
        "ERROR", "E" -> JkhxLogger.Level.ERROR
        else -> JkhxLogger.Level.INFO
    }
    JkhxLogger.log(mapped, tag, message)
}
