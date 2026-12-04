package com.jkhx.player.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.shared.player.PlayerTrack
import com.jkhx.player.shared.player.SharedSubtitleStyle
import com.jkhx.player.shared.subtitle.RemoteSubtitleItem
import com.jkhx.player.shared.tts.SharedTtsVoices
import com.jkhx.player.shared.ui.components.glass.jkhxPlayerGlass
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import kotlin.math.abs
import kotlin.math.roundToInt

private val TextColorOptions = listOf(
    "#FFFFFFFF" to Color(0xFFFFFFFF),
    "#FFFFEB3B" to Color(0xFFFFEB3B),
    "#FF00E5FF" to Color(0xFF00E5FF),
    "#FFFF5252" to Color(0xFFFF5252),
    "#FF00E676" to Color(0xFF00E676),
    "#FFE040FB" to Color(0xFFE040FB),
    "#FFFF9100" to Color(0xFFFF9100)
)

private val OutlineColorOptions = listOf(
    "#FF000000" to Color(0xFF000000),
    "#FFFFFFFF" to Color(0xFFFFFFFF),
    "#FF00E5FF" to Color(0xFF00E5FF),
    "#FFFF5252" to Color(0xFFFF5252)
)

private fun normalizeSubtitleLangCode(raw: String?): String {
    val norm = raw.orEmpty().lowercase().trim()
    if (norm.isBlank() || norm == "und" || norm == "unknown") return ""
    val base = norm.substringBefore('-').substringBefore('_')
    return when (base) {
        "vi", "vie", "viet", "vietnamese", "tiengviet" -> "vi"
        "en", "eng", "english" -> "en"
        "es", "spa", "spanish" -> "es"
        "fr", "fra", "fre", "french" -> "fr"
        "zh", "zho", "chi", "chinese" -> "zh"
        "ja", "jpn", "japanese" -> "ja"
        "ko", "kor", "korean" -> "ko"
        "de", "deu", "ger", "german" -> "de"
        "ru", "rus", "russian" -> "ru"
        "pt", "por", "portuguese" -> "pt"
        "th", "tha", "thai" -> "th"
        "id", "ind", "indonesian" -> "id"
        else -> base
    }
}

@Composable
fun PlayerSubtitlePanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    subtitleTracks: List<PlayerTrack>,
    remoteSubtitles: List<RemoteSubtitleItem>,
    searchingSubtitles: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchOnline: () -> Unit,
    onSelectStreamTrack: (Int) -> Unit,
    onSelectRemoteSubtitle: (RemoteSubtitleItem) -> Unit,
    canTranslateGemini: Boolean,
    translatingStatus: String?,
    onTranslateGemini: () -> Unit,
    subtitleStyle: SharedSubtitleStyle,
    onStyleChange: (SharedSubtitleStyle) -> Unit,
    onResetStyle: () -> Unit,
    voiceoverEnabled: Boolean,
    onVoiceoverToggle: (Boolean) -> Unit,
    voiceoverVoiceId: String,
    onVoiceoverVoiceChange: (String) -> Unit,
    voiceoverDuckingPercent: Int,
    onVoiceoverDuckingChange: (Int) -> Unit,
    voiceoverRate: Double,
    onVoiceoverRateChange: (Double) -> Unit,
    subtitleError: String?
) {
    val strings = LocalAppStrings.current
    val focusManager = LocalFocusManager.current

    val languageGroups = remember(subtitleTracks, remoteSubtitles) {
        val codes = linkedSetOf("vi", "en")
        subtitleTracks.map { normalizeSubtitleLangCode(it.language) }
            .filter { it.isNotBlank() }
            .forEach { codes.add(it) }
        remoteSubtitles.map { normalizeSubtitleLangCode(it.language) }
            .filter { it.isNotBlank() }
            .forEach { codes.add(it) }
        codes.toList()
    }
    var selectedLang by remember { mutableStateOf("all") }
    var portraitTabIndex by remember { mutableStateOf(0) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
                val isWideLandscape = maxWidth >= 600.dp

                val panelModifier = if (isWideLandscape) {
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.92f)
                        .fillMaxHeight(0.86f)
                        .jkhxPlayerGlass(shape = RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.82f)
                        .jkhxPlayerGlass(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                }

                Column(
                    modifier = panelModifier.pointerInput(Unit) { detectTapGestures { } }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.playerSubtitles,
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = strings.close, tint = Color.White)
                        }
                    }

                    subtitleError?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    if (isWideLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Col 1: Languages
                            LanguageColumn(
                                languageGroups = languageGroups,
                                selectedLang = selectedLang,
                                subtitleTracks = subtitleTracks,
                                remoteSubtitles = remoteSubtitles,
                                onSelectLang = { selectedLang = it },
                                onDisableSubtitles = {
                                    onSelectStreamTrack(0)
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .weight(0.24f)
                                    .fillMaxHeight()
                            )

                            // Col 2: Tracks + Online Search + Gemini Translate
                            SubtitleListAndSearchColumn(
                                selectedLang = selectedLang,
                                subtitleTracks = subtitleTracks,
                                remoteSubtitles = remoteSubtitles,
                                searchingSubtitles = searchingSubtitles,
                                searchQuery = searchQuery,
                                onSearchQueryChange = onSearchQueryChange,
                                onSearchOnline = {
                                    focusManager.clearFocus()
                                    onSearchOnline()
                                },
                                onSelectStreamTrack = {
                                    onSelectStreamTrack(it)
                                    onDismiss()
                                },
                                onSelectRemoteSubtitle = {
                                    onSelectRemoteSubtitle(it)
                                    onDismiss()
                                },
                                canTranslateGemini = canTranslateGemini,
                                translatingStatus = translatingStatus,
                                onTranslateGemini = onTranslateGemini,
                                modifier = Modifier
                                    .weight(0.40f)
                                    .fillMaxHeight()
                            )

                            // Col 3: Delay + TTS + Style & Position
                            StyleAndTtsColumn(
                                subtitleStyle = subtitleStyle,
                                onStyleChange = onStyleChange,
                                onResetStyle = onResetStyle,
                                voiceoverEnabled = voiceoverEnabled,
                                onVoiceoverToggle = onVoiceoverToggle,
                                voiceoverVoiceId = voiceoverVoiceId,
                                onVoiceoverVoiceChange = onVoiceoverVoiceChange,
                                voiceoverDuckingPercent = voiceoverDuckingPercent,
                                onVoiceoverDuckingChange = onVoiceoverDuckingChange,
                                voiceoverRate = voiceoverRate,
                                onVoiceoverRateChange = onVoiceoverRateChange,
                                modifier = Modifier
                                    .weight(0.36f)
                                    .fillMaxHeight()
                            )
                        }
                    } else {
                        val tabs = listOf(
                            strings.playerSubTabSubtitles,
                            strings.playerSubTabSearch,
                            strings.playerSubTabStyleTts
                        )
                        TabRow(
                            selectedTabIndex = portraitTabIndex,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary
                        ) {
                            tabs.forEachIndexed { idx, label ->
                                Tab(
                                    selected = portraitTabIndex == idx,
                                    onClick = { portraitTabIndex = idx },
                                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            when (portraitTabIndex) {
                                0 -> Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterChip(
                                            selected = subtitleTracks.none { it.isSelected },
                                            onClick = {
                                                onSelectStreamTrack(0)
                                                onDismiss()
                                            },
                                            label = { Text(strings.playerSubtitlesOff) }
                                        )
                                        FilterChip(
                                            selected = selectedLang == "all",
                                            onClick = { selectedLang = "all" },
                                            label = { Text(strings.allSources) }
                                        )
                                        languageGroups.forEach { code ->
                                            FilterChip(
                                                selected = selectedLang == code,
                                                onClick = { selectedLang = code },
                                                label = { Text(code.uppercase()) }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SubtitleListAndSearchColumn(
                                        selectedLang = selectedLang,
                                        subtitleTracks = subtitleTracks,
                                        remoteSubtitles = remoteSubtitles,
                                        searchingSubtitles = searchingSubtitles,
                                        searchQuery = searchQuery,
                                        onSearchQueryChange = onSearchQueryChange,
                                        onSearchOnline = {
                                            focusManager.clearFocus()
                                            onSearchOnline()
                                        },
                                        onSelectStreamTrack = {
                                            onSelectStreamTrack(it)
                                            onDismiss()
                                        },
                                        onSelectRemoteSubtitle = {
                                            onSelectRemoteSubtitle(it)
                                            onDismiss()
                                        },
                                        canTranslateGemini = canTranslateGemini,
                                        translatingStatus = translatingStatus,
                                        onTranslateGemini = onTranslateGemini,
                                        showSearchBar = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                1 -> SubtitleListAndSearchColumn(
                                    selectedLang = "all",
                                    subtitleTracks = emptyList(),
                                    remoteSubtitles = remoteSubtitles,
                                    searchingSubtitles = searchingSubtitles,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = onSearchQueryChange,
                                    onSearchOnline = {
                                        focusManager.clearFocus()
                                        onSearchOnline()
                                    },
                                    onSelectStreamTrack = {},
                                    onSelectRemoteSubtitle = {
                                        onSelectRemoteSubtitle(it)
                                        onDismiss()
                                    },
                                    canTranslateGemini = canTranslateGemini,
                                    translatingStatus = translatingStatus,
                                    onTranslateGemini = onTranslateGemini,
                                    showSearchBar = true,
                                    modifier = Modifier.fillMaxSize()
                                )

                                else -> StyleAndTtsColumn(
                                    subtitleStyle = subtitleStyle,
                                    onStyleChange = onStyleChange,
                                    onResetStyle = onResetStyle,
                                    voiceoverEnabled = voiceoverEnabled,
                                    onVoiceoverToggle = onVoiceoverToggle,
                                    voiceoverVoiceId = voiceoverVoiceId,
                                    onVoiceoverVoiceChange = onVoiceoverVoiceChange,
                                    voiceoverDuckingPercent = voiceoverDuckingPercent,
                                    onVoiceoverDuckingChange = onVoiceoverDuckingChange,
                                    voiceoverRate = voiceoverRate,
                                    onVoiceoverRateChange = onVoiceoverRateChange,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageColumn(
    languageGroups: List<String>,
    selectedLang: String,
    subtitleTracks: List<PlayerTrack>,
    remoteSubtitles: List<RemoteSubtitleItem>,
    onSelectLang: (String) -> Unit,
    onDisableSubtitles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Column(modifier = modifier) {
        Text(
            text = strings.playerSubLanguagesHeader,
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                val isNone = subtitleTracks.none { it.isSelected } && remoteSubtitles.isEmpty()
                LangPill(
                    label = strings.playerSubtitlesOff,
                    count = 0,
                    selected = isNone,
                    onClick = onDisableSubtitles
                )
            }
            item {
                LangPill(
                    label = strings.allSources,
                    count = subtitleTracks.size + remoteSubtitles.size,
                    selected = selectedLang == "all",
                    onClick = { onSelectLang("all") }
                )
            }
            items(languageGroups) { code ->
                val count = subtitleTracks.count { normalizeSubtitleLangCode(it.language) == code } +
                    remoteSubtitles.count { normalizeSubtitleLangCode(it.language) == code }
                LangPill(
                    label = when (code) {
                        "vi" -> "Tiếng Việt"
                        "en" -> "English"
                        else -> code.uppercase()
                    },
                    count = count,
                    selected = selectedLang == code,
                    onClick = { onSelectLang(code) }
                )
            }
        }
    }
}

@Composable
private fun LangPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (count > 0) {
                Text(
                    text = "$count",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun SubtitleListAndSearchColumn(
    selectedLang: String,
    subtitleTracks: List<PlayerTrack>,
    remoteSubtitles: List<RemoteSubtitleItem>,
    searchingSubtitles: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchOnline: () -> Unit,
    onSelectStreamTrack: (Int) -> Unit,
    onSelectRemoteSubtitle: (RemoteSubtitleItem) -> Unit,
    canTranslateGemini: Boolean,
    translatingStatus: String?,
    onTranslateGemini: () -> Unit,
    showSearchBar: Boolean = true,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val filteredTracks = remember(subtitleTracks, selectedLang) {
        if (selectedLang == "all") subtitleTracks
        else subtitleTracks.filter { normalizeSubtitleLangCode(it.language) == selectedLang }
    }
    val filteredRemote = remember(remoteSubtitles, selectedLang) {
        if (selectedLang == "all") remoteSubtitles
        else remoteSubtitles.filter { normalizeSubtitleLangCode(it.language) == selectedLang }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showSearchBar) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.09f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = strings.playerSubSearchPlaceholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.45f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearchOnline() }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(
                        onClick = onSearchOnline,
                        enabled = !searchingSubtitles,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (searchingSubtitles) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        } else {
                            Icon(
                                imageVector = if (remoteSubtitles.isEmpty()) Icons.Default.Search else Icons.Default.Refresh,
                                contentDescription = strings.playerSearchSubtitles,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (canTranslateGemini) {
            Button(
                onClick = onTranslateGemini,
                enabled = translatingStatus == null,
                shape = ShapeTokens.Button,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(translatingStatus ?: strings.playerTranslateGemini, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filteredTracks, key = { "track_${it.id}" }) { track ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (track.isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectStreamTrack(track.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            track.language?.takeIf { it.isNotBlank() }?.let { lang ->
                                Text(
                                    text = lang.uppercase(),
                                    color = Color.White.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        if (track.isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            items(filteredRemote, key = { "remote_${it.id}" }) { item ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectRemoteSubtitle(item) }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = "${item.providerName} • ${item.language.uppercase()}",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = item.title,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!searchingSubtitles && filteredTracks.isEmpty() && filteredRemote.isEmpty()) {
                item {
                    Text(
                        text = strings.playerNoSubtitlesFound,
                        color = Color.White.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleAndTtsColumn(
    subtitleStyle: SharedSubtitleStyle,
    onStyleChange: (SharedSubtitleStyle) -> Unit,
    onResetStyle: () -> Unit,
    voiceoverEnabled: Boolean,
    onVoiceoverToggle: (Boolean) -> Unit,
    voiceoverVoiceId: String,
    onVoiceoverVoiceChange: (String) -> Unit,
    voiceoverDuckingPercent: Int,
    onVoiceoverDuckingChange: (Int) -> Unit,
    voiceoverRate: Double,
    onVoiceoverRateChange: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Subtitle Delay
        item {
            StepperRow(
                label = strings.playerSubDelay,
                valueText = "${subtitleStyle.delaySec}s",
                onDecrease = {
                    val next = ((subtitleStyle.delaySec * 10.0).roundToInt() - 5).coerceIn(-100, 100) / 10.0
                    onStyleChange(subtitleStyle.copy(delaySec = next))
                },
                onIncrease = {
                    val next = ((subtitleStyle.delaySec * 10.0).roundToInt() + 5).coerceIn(-100, 100) / 10.0
                    onStyleChange(subtitleStyle.copy(delaySec = next))
                }
            )
        }

        // 2. TTS Voiceover full controls
        item {
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.RecordVoiceOver,
                        contentDescription = null,
                        tint = if (voiceoverEnabled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.playerTtsSection,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(checked = voiceoverEnabled, onCheckedChange = onVoiceoverToggle)
            }

            if (voiceoverEnabled) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(strings.playerTtsVoice, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SharedTtsVoices.take(3).forEach { voice ->
                        ChoiceChipButton(
                            label = voice.name,
                            selected = voiceoverVoiceId == voice.id,
                            onClick = { onVoiceoverVoiceChange(voice.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SharedTtsVoices.drop(3).forEach { voice ->
                        ChoiceChipButton(
                            label = voice.name,
                            selected = voiceoverVoiceId == voice.id,
                            onClick = { onVoiceoverVoiceChange(voice.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text("${strings.playerTtsDucking}: $voiceoverDuckingPercent%", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(20, 35, 50).forEach { pct ->
                        ChoiceChipButton(
                            label = "$pct%",
                            selected = voiceoverDuckingPercent == pct,
                            onClick = { onVoiceoverDuckingChange(pct) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text("${strings.playerTtsRate}: ${voiceoverRate}x", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1.0, 1.15, 1.25, 1.4).forEach { rate ->
                        ChoiceChipButton(
                            label = "${rate}x",
                            selected = abs(voiceoverRate - rate) < 0.05,
                            onClick = { onVoiceoverRateChange(rate) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
        }

        // 3. Font Scale
        item {
            StepperRow(
                label = strings.playerSubScale,
                valueText = "${subtitleStyle.scale}x",
                onDecrease = {
                    val next = ((subtitleStyle.scale * 10.0).roundToInt() - 1).coerceIn(6, 18) / 10.0
                    onStyleChange(subtitleStyle.copy(scale = next))
                },
                onIncrease = {
                    val next = ((subtitleStyle.scale * 10.0).roundToInt() + 1).coerceIn(6, 18) / 10.0
                    onStyleChange(subtitleStyle.copy(scale = next))
                }
            )
        }

        // 4. Vertical Position (sub-pos 50..100)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                StepperRow(
                    label = strings.playerSubPosition,
                    valueText = "${subtitleStyle.verticalPos}%",
                    onDecrease = {
                        onStyleChange(subtitleStyle.copy(verticalPos = (subtitleStyle.verticalPos - 2).coerceIn(50, 100)))
                    },
                    onIncrease = {
                        onStyleChange(subtitleStyle.copy(verticalPos = (subtitleStyle.verticalPos + 2).coerceIn(50, 100)))
                    }
                )
                Text(
                    text = strings.playerSubPositionHint,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp
                )
            }
        }

        // 5. Bold toggle
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.playerSubBold, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = subtitleStyle.isBold,
                    onCheckedChange = { onStyleChange(subtitleStyle.copy(isBold = it)) }
                )
            }
        }

        // 6. Text Color swatches
        item {
            Text(strings.playerSubTextColor, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextColorOptions.forEach { (hex, color) ->
                    val selected = subtitleStyle.textColorHex.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(color, CircleShape)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                            .clickable { onStyleChange(subtitleStyle.copy(textColorHex = hex)) }
                    )
                }
            }
        }

        // 7. Outline toggle + Outline Color
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.playerSubOutline, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = subtitleStyle.outlineEnabled,
                    onCheckedChange = { onStyleChange(subtitleStyle.copy(outlineEnabled = it)) }
                )
            }
            if (subtitleStyle.outlineEnabled) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(strings.playerSubOutlineColor, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineColorOptions.forEach { (hex, color) ->
                        val selected = subtitleStyle.outlineColorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(color, CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                                .clickable { onStyleChange(subtitleStyle.copy(outlineColorHex = hex)) }
                        )
                    }
                }
            }
        }

        // 8. Reset Defaults
        item {
            TextButton(
                onClick = onResetStyle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.playerSubResetStyle, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onDecrease)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Remove, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = valueText,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onIncrease)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ChoiceChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.10f),
        modifier = modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
