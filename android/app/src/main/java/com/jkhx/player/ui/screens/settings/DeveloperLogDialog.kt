package com.jkhx.player.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jkhx.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DevLogFilter(val labelRes: Int) {
    ALL(R.string.dev_log_filter_all),
    ERROR(R.string.dev_log_filter_error),
    WARN(R.string.dev_log_filter_warn),
    STREMIO(R.string.dev_log_filter_stremio),
    JSNG(R.string.dev_log_filter_jsng),
    CS3(R.string.dev_log_filter_cs3),
    PLAYER(R.string.dev_log_filter_player)
}

@Composable
fun DeveloperLogDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var rawLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(DevLogFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    suspend fun loadLogs() {
        isLoading = true
        val lines = withContext(Dispatchers.IO) {
            readOwnProcessLogcat(maxLines = 400)
        }
        rawLines = lines
        isLoading = false
        if (lines.isNotEmpty()) {
            listState.scrollToItem((lines.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(Unit) {
        loadLogs()
    }

    val filteredLines = remember(rawLines, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        rawLines.filter { line ->
            val matchLevel = when (selectedFilter) {
                DevLogFilter.ALL -> true
                DevLogFilter.ERROR -> line.contains(" E/") || line.contains(" E ")
                DevLogFilter.WARN -> line.contains(" W/") || line.contains(" W ")
                DevLogFilter.STREMIO -> {
                    val lower = line.lowercase()
                    lower.contains("stremio") || lower.contains("addon") ||
                        lower.contains("manifest.json") || lower.contains("jtorrent") ||
                        lower.contains("torrent") || lower.contains("torrserver")
                }
                DevLogFilter.JSNG -> {
                    val lower = line.lowercase()
                    lower.contains("quickjs") || lower.contains("jsng") ||
                        lower.contains("pluginruntime") || lower.contains("httpbridge") ||
                        lower.contains("pluginmanager") || lower.contains("qjs")
                }
                DevLogFilter.CS3 -> {
                    val lower = line.lowercase()
                    lower.contains("cloudstream") || lower.contains("cs3") ||
                        lower.contains("wogplayer") || lower.contains("abyss") ||
                        lower.contains("sextop") || lower.contains("sexx") ||
                        lower.contains("xhamster") || lower.contains("pornhub") ||
                        lower.contains("500phim") || lower.contains("sieutamphim")
                }
                DevLogFilter.PLAYER -> {
                    val lower = line.lowercase()
                    lower.contains("exoplayer") || lower.contains("playerscreen") ||
                        lower.contains("mpv") || lower.contains("webview") ||
                        lower.contains("mediasource") || lower.contains("playbackexception")
                }
            }
            val matchQuery = q.isBlank() || line.lowercase().contains(q)
            matchLevel && matchQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dev_log_dialog_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.dev_log_line_count, filteredLines.size, rawLines.size),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { scope.launch { loadLogs() } },
                        enabled = !isLoading
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = null)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DevLogFilter.values().forEach { filter ->
                        val active = filter == selectedFilter
                        Surface(
                            onClick = { selectedFilter = filter },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                            )
                        ) {
                            Text(
                                text = stringResource(filter.labelRes),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Search input
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.dev_log_search_hint), fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Log list
                Surface(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0E1014),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                ) {
                    if (isLoading && rawLines.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                        }
                    } else if (filteredLines.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.dev_log_empty),
                                color = Color(0xFF9CA3AF),
                                fontSize = 12.5.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            items(filteredLines) { line ->
                                val lineColor = when {
                                    line.contains(" E/") || line.contains(" E ") -> Color(0xFFF87171)
                                    line.contains(" W/") || line.contains(" W ") -> Color(0xFFFBBF24)
                                    line.contains(" I/") || line.contains(" I ") -> Color(0xFF93C5FD)
                                    else -> Color(0xFFD1D5DB)
                                }
                                Text(
                                    text = line,
                                    color = lineColor,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Transparent)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action bar: Clear | Copy | Share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor() }
                                }
                                rawLines = emptyList()
                                Toast.makeText(context, context.getString(R.string.dev_log_cleared_toast), Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_log_btn_clear), fontSize = 12.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val text = filteredLines.joinToString("\n")
                            if (text.isNotBlank()) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("JKHX Logs", text))
                                Toast.makeText(context, context.getString(R.string.dev_log_copied_toast), Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = filteredLines.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_log_btn_copy), fontSize = 12.sp, maxLines = 1)
                    }

                    Button(
                        onClick = {
                            val text = filteredLines.joinToString("\n")
                            if (text.isNotBlank()) {
                                runCatching {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "JKHX Player Logs")
                                        putExtra(Intent.EXTRA_TEXT, text.takeLast(60_000))
                                    }
                                    context.startActivity(Intent.createChooser(send, context.getString(R.string.dev_log_btn_share)))
                                }
                            }
                        },
                        enabled = filteredLines.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.dev_log_btn_share), fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun readOwnProcessLogcat(maxLines: Int): List<String> {
    return runCatching {
        val pid = Process.myPid().toString()
        val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=$pid"))
        val lines = proc.inputStream.bufferedReader().useLines { seq ->
            val deque = ArrayDeque<String>(maxLines + 1)
            seq.forEach { line ->
                if (line.isNotBlank() && !line.startsWith("---------")) {
                    if (deque.size >= maxLines) deque.removeFirst()
                    deque.addLast(line)
                }
            }
            deque.toList()
        }
        proc.destroy()
        lines
    }.getOrElse { err ->
        listOf("E/DeveloperLog: Cannot read logcat: ${err.message}")
    }
}
