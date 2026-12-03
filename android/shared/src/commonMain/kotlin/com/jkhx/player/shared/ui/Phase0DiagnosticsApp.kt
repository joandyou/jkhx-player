package com.jkhx.player.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.shared.diagnostics.CoreSelfTestRunner
import com.jkhx.player.shared.diagnostics.SelfTestReport
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.logging.LogPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Phase0DarkColors = darkColorScheme(
    primary = Color(0xFF4FC3F7),
    onPrimary = Color(0xFF06131A),
    background = Color(0xFF0D0F14),
    surface = Color(0xFF171B24),
    surfaceVariant = Color(0xFF202634),
    onBackground = Color(0xFFECEFF4),
    onSurface = Color(0xFFECEFF4),
    error = Color(0xFFFF6B6B)
)

private val TagFilters = listOf("ALL", "App", "QuickJS", "Sniffer", "LocalProxy", "MPV", "Network", "Crash")

@Composable
fun Phase0DiagnosticsApp(
    appVersion: String,
    onShareLogs: (String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    LaunchedEffect(Unit) {
        JkhxLogger.refreshCrashLog()
        JkhxLogger.info("App", "Phase 1 Diagnostics ready (version=$appVersion, platform=${LogPlatform.platformName()})")
    }

    val entries by JkhxLogger.entries.collectAsState()
    val crashLog by JkhxLogger.crashLog.collectAsState()
    val lanConfig by JkhxLogger.lanConfig.collectAsState()

    var selectedTag by remember { mutableStateOf("ALL") }
    var hostInput by remember(lanConfig.host) { mutableStateOf(lanConfig.host.ifBlank { "192.168.123.4" }) }
    var portInput by remember(lanConfig.port) { mutableStateOf(lanConfig.port.toString()) }
    var lanStatusMessage by remember { mutableStateOf<String?>(null) }
    var armCrashTest by remember { mutableStateOf(false) }
    var isRunningSelfTest by remember { mutableStateOf(false) }
    var selfTestReport by remember { mutableStateOf<SelfTestReport?>(null) }

    val coroutineScope = rememberCoroutineScope()

    val filteredEntries = remember(entries, selectedTag) {
        if (selectedTag == "ALL") entries.asReversed()
        else entries.filter { it.tag.equals(selectedTag, ignoreCase = true) }.asReversed()
    }

    MaterialTheme(colorScheme = Phase0DarkColors) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                Column {
                    Text(
                        text = "JKHX Player iOS — Diagnostics",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "v$appVersion • ${LogPlatform.platformName()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f)
                    )
                }
            }

            if (!crashLog.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3A161A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Phát hiện Crash Log trước đó (last_crash.log)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF8A8A)
                        )
                        Text(
                            text = crashLog.orEmpty().take(1200),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color(0xFFFFD6D6)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onShareLogs(JkhxLogger.exportLogsText()) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6B6B))
                            ) {
                                Text("Export Crash")
                            }
                            OutlinedButton(onClick = { JkhxLogger.clearCrashLog() }) {
                                Text("Xoá Crash Log")
                            }
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Phase 1 & 2 Core Self-Test",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            enabled = !isRunningSelfTest,
                            onClick = {
                                isRunningSelfTest = true
                                coroutineScope.launch {
                                    selfTestReport = CoreSelfTestRunner.runAll()
                                    isRunningSelfTest = false
                                }
                            }
                        ) {
                            Text(if (isRunningSelfTest) "Đang chạy..." else "Run Self-Test")
                        }
                    }
                    selfTestReport?.let { report ->
                        Text(
                            text = report.summary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (report.passed) Color(0xFF81C784) else Color(0xFFFF8A8A)
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LAN UDP Log Streamer",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Switch(
                            checked = lanConfig.enabled,
                            onCheckedChange = { enabled ->
                                val parsedPort = portInput.toIntOrNull() ?: 9999
                                JkhxLogger.updateLanConfig(enabled, hostInput, parsedPort)
                                lanStatusMessage = if (enabled) "Đã lưu & bật UDP tới $hostInput:$parsedPort" else "Đã tắt LAN log"
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("IP LAN") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val parsedPort = portInput.toIntOrNull() ?: 9999
                                JkhxLogger.updateLanConfig(lanConfig.enabled, hostInput, parsedPort)
                                coroutineScope.launch {
                                    val ok = withContext(Dispatchers.Default) {
                                        JkhxLogger.sendLanPing()
                                    }
                                    lanStatusMessage = if (ok) "Gửi UDP ping thành công" else "Không gửi được UDP ping"
                                }
                            }
                        ) {
                            Text("Test UDP Ping")
                        }
                        if (lanStatusMessage != null) {
                            Text(
                                text = lanStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = {
                    JkhxLogger.info("App", "Manual diagnostic log entry")
                }) {
                    Text("Ghi Log")
                }
                OutlinedButton(onClick = { onShareLogs(JkhxLogger.exportLogsText()) }) {
                    Text("Share Logs")
                }
                OutlinedButton(onClick = { JkhxLogger.clearLogs() }) {
                    Text("Xoá Log")
                }
                OutlinedButton(
                    onClick = {
                        if (!armCrashTest) {
                            armCrashTest = true
                            JkhxLogger.warn("Crash", "Tap 'Xác nhận Crash' một lần nữa để kiểm thử POSIX signal handler")
                        } else {
                            LogPlatform.triggerTestNativeCrash()
                        }
                    }
                ) {
                    Text(if (armCrashTest) "Xác nhận Crash" else "Test Crash")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TagFilters.forEach { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = { selectedTag = tag },
                        label = { Text(tag, fontSize = 12.sp) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filteredEntries, key = { it.id }) { entry ->
                    val entryColor = when (entry.level) {
                        JkhxLogger.Level.DEBUG -> Color(0xFF9AA5B4)
                        JkhxLogger.Level.INFO -> Color(0xFFE5E9F0)
                        JkhxLogger.Level.WARN -> Color(0xFFFFD166)
                        JkhxLogger.Level.ERROR -> Color(0xFFFF6B6B)
                    }
                    Text(
                        text = entry.formatLine(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = entryColor
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
