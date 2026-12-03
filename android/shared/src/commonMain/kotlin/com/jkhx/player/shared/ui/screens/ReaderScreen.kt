package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.database.entity.HistoryEntity
import com.jkhx.player.core.model.EpisodeData
import com.jkhx.player.core.model.EpisodeServer
import com.jkhx.player.core.model.EpisodeStream
import com.jkhx.player.core.model.MovieDetail
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.JkhxLogger
import com.jkhx.player.shared.platform.PlatformOrientation
import com.jkhx.player.shared.platform.ScreenOrientationLock
import com.jkhx.player.shared.settings.SettingsStore
import com.jkhx.player.shared.tts.PlatformTts
import com.jkhx.player.shared.ui.components.EmptyStateCard
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.launch

private const val KEY_READER_THEME = "jkhx_reader_theme"
private const val KEY_READER_FONT_SIZE = "jkhx_reader_font_size"

private enum class ReaderColorTheme(val id: String, val bg: Color, val fg: Color) {
    DARK("dark", Color(0xFF121214), Color(0xFFE5E5E7)),
    LIGHT("light", Color(0xFFFAFAFA), Color(0xFF1A1A1A)),
    SEPIA("sepia", Color(0xFFF4ECD8), Color(0xFF433422));

    companion object {
        fun fromId(id: String?): ReaderColorTheme =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

@Composable
fun ReaderScreen(
    container: JkhxAppContainer,
    providerId: String,
    detail: MovieDetail,
    server: EpisodeServer,
    initialEpisode: EpisodeData,
    initialStream: EpisodeStream?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val scope = rememberCoroutineScope()

    var isTtsReading by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        PlatformOrientation.setLock(ScreenOrientationLock.PORTRAIT)
        PlatformTts.setSpeakingCallback { speaking -> isTtsReading = speaking }
        onDispose {
            PlatformTts.setSpeakingCallback(null)
            PlatformTts.stop()
            PlatformOrientation.setLock(ScreenOrientationLock.UNLOCKED)
        }
    }

    val chapters = server.episodes
    var currentIndex by remember(initialEpisode.id) {
        mutableStateOf(chapters.indexOfFirst { it.id == initialEpisode.id }.coerceAtLeast(0))
    }
    val currentEpisode = chapters.getOrNull(currentIndex) ?: initialEpisode

    var stream by remember(currentEpisode.id) {
        mutableStateOf(if (currentEpisode.id == initialEpisode.id) initialStream else null)
    }
    var isLoading by remember { mutableStateOf(stream == null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showBars by remember { mutableStateOf(true) }

    var readerTheme by remember {
        mutableStateOf(ReaderColorTheme.fromId(SettingsStore.getString(KEY_READER_THEME, "dark")))
    }
    var fontSizeSp by remember {
        mutableStateOf(SettingsStore.getInt(KEY_READER_FONT_SIZE, 18).coerceIn(14, 26))
    }

    val pluginReferer = remember(providerId) {
        val record = container.pluginManager.getInstalledRecords().firstOrNull { it.manifest.id == providerId }
        record?.customDomain ?: record?.manifest?.defaultDomain
    }

    fun loadChapter(targetEpisode: EpisodeData, preloaded: EpisodeStream? = null) {
        scope.launch {
            isLoading = true
            errorMsg = null
            runCatching {
                container.database?.historyDao()?.upsert(
                    HistoryEntity(
                        id = "$providerId:${detail.slug}",
                        providerId = providerId,
                        movieSlug = detail.slug,
                        movieName = detail.name,
                        thumbUrl = detail.posterUrl ?: detail.thumbUrl,
                        lastEpisodeId = targetEpisode.id,
                        lastEpisodeName = targetEpisode.name
                    )
                )
            }
            if (preloaded != null) {
                stream = preloaded
                isLoading = false
                return@launch
            }
            runCatching {
                val plugin = container.pluginManager.getPlugin(providerId)
                    ?: error("Plugin $providerId not loaded")
                plugin.getStream(targetEpisode)
            }.onSuccess { loaded ->
                stream = loaded
            }.onFailure { err ->
                JkhxLogger.warn("App", "Reader load error: ${err.message}")
                errorMsg = err.message
            }
            isLoading = false
        }
    }

    LaunchedEffect(currentEpisode.id) {
        PlatformTts.stop()
        val pre = if (currentEpisode.id == initialEpisode.id) initialStream else null
        loadChapter(currentEpisode, pre)
    }

    val activeStream = stream
    val isComic = activeStream?.images?.isNotEmpty() == true || activeStream?.type == "image_list"
    val bgColor = if (isComic) Color.Black else readerTheme.bg
    val fgColor = if (isComic) Color.White else readerTheme.fg

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showBars = !showBars }
    ) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            activeStream == null -> {
                Box(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = dimens.space32),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyStateCard(
                        title = strings.errorPrefix,
                        subtitle = errorMsg ?: strings.readerNoContent,
                        actionLabel = strings.reload,
                        onAction = { loadChapter(currentEpisode) }
                    )
                }
            }
            isComic -> {
                val images = activeStream.images
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 64.dp)
                ) {
                    itemsIndexed(images, key = { idx, url -> "${idx}_$url" }) { idx, imageUrl ->
                        JkhxAsyncImage(
                            url = imageUrl,
                            contentDescription = "${strings.readerPageCounter} ${idx + 1}",
                            contentScale = ContentScale.FillWidth,
                            referer = activeStream.headers["Referer"] ?: pluginReferer,
                            headers = activeStream.headers,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        ChapterNavFooter(
                            hasPrev = currentIndex > 0,
                            hasNext = currentIndex < chapters.lastIndex,
                            onPrev = { if (currentIndex > 0) currentIndex-- },
                            onNext = { if (currentIndex < chapters.lastIndex) currentIndex++ }
                        )
                    }
                }
            }
            else -> {
                val rawText = activeStream.content.orEmpty()
                val formattedText = remember(rawText) { formatNovelContent(rawText) }
                if (formattedText.isBlank()) {
                    Box(
                        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = dimens.space32),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        EmptyStateCard(
                            title = strings.readerNoContent,
                            subtitle = currentEpisode.name
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = dimens.space20, vertical = 72.dp),
                        verticalArrangement = Arrangement.spacedBy(dimens.space16)
                    ) {
                        Text(
                            text = currentEpisode.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = fgColor
                        )
                        Text(
                            text = formattedText,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.6f).sp
                            ),
                            color = fgColor
                        )
                        ChapterNavFooter(
                            hasPrev = currentIndex > 0,
                            hasNext = currentIndex < chapters.lastIndex,
                            onPrev = { if (currentIndex > 0) currentIndex-- },
                            onNext = { if (currentIndex < chapters.lastIndex) currentIndex++ }
                        )
                    }
                }
            }
        }

        if (showBars) {
            // TopBar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = dimens.space8, vertical = dimens.space6),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detail.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentEpisode.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = SharedAppTheme.colors.subText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom Controls
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = dimens.space12, vertical = dimens.space8),
                    verticalArrangement = Arrangement.spacedBy(dimens.space6)
                ) {
                    if (!isComic) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(dimens.space6)) {
                                val themeOptions = listOf(
                                    ReaderColorTheme.LIGHT to strings.readerThemeLight,
                                    ReaderColorTheme.DARK to strings.readerThemeDark,
                                    ReaderColorTheme.SEPIA to strings.readerThemeSepia
                                )
                                themeOptions.forEach { (t, label) ->
                                    FilterChip(
                                        selected = readerTheme == t,
                                        onClick = {
                                            readerTheme = t
                                            SettingsStore.putString(KEY_READER_THEME, t.id)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (fontSizeSp > 14) {
                                            fontSizeSp -= 2
                                            SettingsStore.putInt(KEY_READER_FONT_SIZE, fontSizeSp)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = null)
                                }
                                Text("${fontSizeSp}sp", style = MaterialTheme.typography.labelLarge)
                                IconButton(
                                    onClick = {
                                        if (fontSizeSp < 26) {
                                            fontSizeSp += 2
                                            SettingsStore.putInt(KEY_READER_FONT_SIZE, fontSizeSp)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0,
                            shape = ShapeTokens.Button
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.readerPrevChapter)
                        }
                        Text(
                            text = "${currentIndex + 1}/${chapters.size.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (!isComic && !activeStream?.content.isNullOrBlank()) {
                            IconButton(
                                onClick = {
                                    if (isTtsReading) {
                                        PlatformTts.stop()
                                    } else {
                                        val clean = formatNovelContent(activeStream?.content.orEmpty())
                                        val lang = if (container.language.value.code == "vi") "vi-VN" else "en-US"
                                        PlatformTts.speak(clean, lang, container.getVoiceoverRate())
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isTtsReading) Icons.Default.Stop else Icons.Default.RecordVoiceOver,
                                    contentDescription = if (isTtsReading) strings.readerStopTts else strings.readerListenTts,
                                    tint = if (isTtsReading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Button(
                            onClick = { if (currentIndex < chapters.lastIndex) currentIndex++ },
                            enabled = currentIndex < chapters.lastIndex,
                            shape = ShapeTokens.Button
                        ) {
                            Text(strings.readerNextChapter)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterNavFooter(
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        OutlinedButton(onClick = onPrev, enabled = hasPrev, shape = ShapeTokens.Button) {
            Text(strings.readerPrevChapter)
        }
        Button(onClick = onNext, enabled = hasNext, shape = ShapeTokens.Button) {
            Text(strings.readerNextChapter)
        }
    }
}

private fun formatNovelContent(raw: String): String {
    return raw
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
        .replace(Regex("</div>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}
