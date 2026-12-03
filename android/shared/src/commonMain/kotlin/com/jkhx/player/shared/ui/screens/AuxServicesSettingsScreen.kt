package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.network.currentTimeMillis
import com.jkhx.player.core.network.encodeUrlComponent
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.tts.PlatformTts
import com.jkhx.player.shared.ui.components.glass.jkhxGlassSurface
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import com.jkhx.player.shared.ui.theme.SuccessGreen
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.isSuccess
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

@Composable
fun AuxServicesSettingsScreen(
    container: JkhxAppContainer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var engineMode by remember { mutableStateOf(container.getStreamingEngineMode()) }
    var torrUrl by remember { mutableStateOf(container.getTorrServerUrl()) }
    var torrUser by remember { mutableStateOf(container.getTorrServerUsername()) }
    var torrPass by remember { mutableStateOf(container.getTorrServerPassword()) }
    var stremioUrl by remember { mutableStateOf(container.getStremioServerUrl()) }
    var checkingServer by remember { mutableStateOf(false) }
    var serverHealthStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var geminiKey by remember { mutableStateOf(container.getGeminiApiKey()) }
    var geminiModel by remember { mutableStateOf(container.getGeminiModel()) }
    var openSubKey by remember { mutableStateOf(container.getOpenSubtitlesApiKey()) }
    var subdlKey by remember { mutableStateOf(container.getSubdlApiKey()) }
    var tmdbKey by remember { mutableStateOf(container.getTmdbApiKey()) }
    var testingGemini by remember { mutableStateOf(false) }
    var geminiTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var ttsEndpoint by remember { mutableStateOf(container.getTtsGatewayEndpoint()) }
    var ttsKey by remember { mutableStateOf(container.getTtsGatewayApiKey()) }
    var testingTts by remember { mutableStateOf(false) }
    var ttsTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var testingTmdb by remember { mutableStateOf(false) }
    var tmdbTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    suspend fun runTmdbTest(key: String) {
        val clean = key.filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
        if (clean.isBlank()) {
            tmdbTestResult = false to "Chưa nhập TMDB API Key"
            return
        }
        testingTmdb = true
        val start = currentTimeMillis()
        tmdbTestResult = runCatching {
            withTimeout(8_000L) {
                val resp = if (clean.startsWith("eyJ")) {
                    container.imageHttpClient.get("https://api.themoviedb.org/3/configuration") {
                        header("Authorization", "Bearer $clean")
                        header("Accept", "application/json")
                    }
                } else {
                    container.imageHttpClient.get(
                        "https://api.themoviedb.org/3/configuration?api_key=${encodeUrlComponent(clean)}"
                    ) {
                        header("Accept", "application/json")
                    }
                }
                val ms = currentTimeMillis() - start
                if (resp.status.isSuccess()) {
                    true to "${strings.serverOnline} (${ms}ms)"
                } else {
                    false to "HTTP ${resp.status.value}"
                }
            }
        }.getOrElse { err ->
            false to (err.message?.take(50) ?: strings.serverOffline)
        }
        testingTmdb = false
    }

    LaunchedEffect(Unit) {
        val activeUrl = if (engineMode == "torrserver") torrUrl.trim() else stremioUrl.trim()
        if (activeUrl.isNotBlank()) {
            launch {
                checkingServer = true
                val client = container.pluginManager.getStremioClient()
                val health = if (engineMode == "torrserver") {
                    client.checkTorrServerHealth(activeUrl, container.getTorrServerAuthHeader())
                } else {
                    client.checkStreamingServerHealth(activeUrl)
                }
                serverHealthStatus = if (health.isOnline) {
                    val ver = health.version?.let { " v$it" }.orEmpty()
                    true to "${strings.serverOnline}$ver (${health.latencyMs}ms)"
                } else {
                    val detail = health.version?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    false to "${strings.serverOffline}$detail"
                }
                checkingServer = false
            }
        }
        if (geminiKey.isNotBlank()) {
            launch {
                testingGemini = true
                geminiTestResult = container.subtitleService.testGeminiConnection(geminiKey, geminiModel)
                testingGemini = false
            }
        }
        if (tmdbKey.isNotBlank()) {
            launch { runTmdbTest(tmdbKey) }
        }
        if (ttsEndpoint.isNotBlank()) {
            launch {
                testingTts = true
                val start = currentTimeMillis()
                val bytes = container.ttsGatewayClient.synthesize(
                    endpoint = ttsEndpoint,
                    apiKey = ttsKey,
                    text = "Test",
                    voiceId = container.getTtsVoiceId(),
                    speechRate = 1.0
                )
                val elapsed = currentTimeMillis() - start
                ttsTestResult = if (bytes != null && bytes.isNotEmpty()) {
                    true to "${strings.ttsGatewayTestOk} (${elapsed}ms)"
                } else {
                    false to "${strings.ttsGatewayTestFail} (${elapsed}ms)"
                }
                testingTts = false
            }
        }
    }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun saveDirectStreaming() {
        container.setStreamingEngineMode(engineMode)
        container.setTorrServerUrl(torrUrl)
        container.setTorrServerUsername(torrUser)
        container.setTorrServerPassword(torrPass)
        container.setStremioServerUrl(stremioUrl)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { dismissKeyboard() })
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.space8, vertical = dimens.space6),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
            }
            Text(
                text = strings.auxServicesTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(dimens.space16),
            verticalArrangement = Arrangement.spacedBy(dimens.space16)
        ) {
            // Card 1: Direct Streaming (TorrServer & Stremio Server)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.directStreamingSection,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ConnectionStatusBadge(
                        isChecking = checkingServer,
                        status = serverHealthStatus,
                        isConfigured = (if (engineMode == "torrserver") torrUrl else stremioUrl).isNotBlank()
                    )
                }
                Spacer(modifier = Modifier.height(dimens.space8))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jkhxGlassSurface(shape = ShapeTokens.Card)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space10)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(dimens.space8)) {
                            FilterChip(
                                selected = engineMode == "torrserver",
                                onClick = {
                                    engineMode = "torrserver"
                                    container.setStreamingEngineMode("torrserver")
                                    serverHealthStatus = null
                                },
                                label = { Text(strings.serverModeTorrServer) }
                            )
                            FilterChip(
                                selected = engineMode == "stremio",
                                onClick = {
                                    engineMode = "stremio"
                                    container.setStreamingEngineMode("stremio")
                                    serverHealthStatus = null
                                },
                                label = { Text(strings.serverModeStremio) }
                            )
                        }

                        if (engineMode == "torrserver") {
                            OutlinedTextField(
                                value = torrUrl,
                                onValueChange = { torrUrl = it },
                                label = { Text(strings.torrServerUrlLabel) },
                                singleLine = true,
                                trailingIcon = {
                                    if (torrUrl.isNotEmpty()) {
                                        IconButton(onClick = { torrUrl = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = null)
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    saveDirectStreaming()
                                    dismissKeyboard()
                                }),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = torrUser,
                                onValueChange = { torrUser = it },
                                label = { Text(strings.torrServerUserLabel) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    saveDirectStreaming()
                                    dismissKeyboard()
                                }),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = torrPass,
                                onValueChange = { torrPass = it },
                                label = { Text(strings.torrServerPassLabel) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    saveDirectStreaming()
                                    dismissKeyboard()
                                }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = stremioUrl,
                                onValueChange = { stremioUrl = it },
                                label = { Text(strings.stremioServerUrlLabel) },
                                singleLine = true,
                                trailingIcon = {
                                    if (stremioUrl.isNotEmpty()) {
                                        IconButton(onClick = { stremioUrl = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = null)
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    saveDirectStreaming()
                                    dismissKeyboard()
                                }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    dismissKeyboard()
                                    saveDirectStreaming()
                                    scope.launch {
                                        checkingServer = true
                                        val client = container.pluginManager.getStremioClient()
                                        val health = if (engineMode == "torrserver") {
                                            client.checkTorrServerHealth(torrUrl.trim(), container.getTorrServerAuthHeader())
                                        } else {
                                            client.checkStreamingServerHealth(stremioUrl.trim())
                                        }
                                        serverHealthStatus = if (health.isOnline) {
                                            val ver = health.version?.let { " v$it" }.orEmpty()
                                            true to "${strings.serverOnline}$ver (${health.latencyMs}ms)"
                                        } else {
                                            val detail = health.version?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                            false to "${strings.serverOffline}$detail"
                                        }
                                        checkingServer = false
                                    }
                                },
                                enabled = !checkingServer,
                                shape = ShapeTokens.Button
                            ) {
                                if (checkingServer) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(strings.checkServerHealth)
                                }
                            }
                            serverHealthStatus?.let { (ok, msg) ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) SuccessGreen else MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Button(
                            onClick = {
                                dismissKeyboard()
                                saveDirectStreaming()
                            },
                            shape = ShapeTokens.Button,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.save)
                        }
                    }
                }
            }

            // Card 2: AI Services & Subtitles
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.aiServicesSection,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ConnectionStatusBadge(
                        isChecking = testingGemini,
                        status = geminiTestResult,
                        isConfigured = geminiKey.isNotBlank()
                    )
                }
                Spacer(modifier = Modifier.height(dimens.space8))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jkhxGlassSurface(shape = ShapeTokens.Card)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space10)
                    ) {
                        OutlinedTextField(
                            value = geminiKey,
                            onValueChange = { geminiKey = it },
                            label = { Text(strings.geminiApiKeyLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setGeminiApiKey(geminiKey)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = geminiModel,
                            onValueChange = { geminiModel = it },
                            label = { Text(strings.geminiModelLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setGeminiModel(geminiModel)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    dismissKeyboard()
                                    container.setGeminiApiKey(geminiKey)
                                    container.setGeminiModel(geminiModel)
                                    scope.launch {
                                        testingGemini = true
                                        geminiTestResult = container.subtitleService.testGeminiConnection(geminiKey, geminiModel)
                                        testingGemini = false
                                    }
                                },
                                enabled = !testingGemini,
                                shape = ShapeTokens.Button
                            ) {
                                if (testingGemini) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(strings.testConnection)
                                }
                            }
                            geminiTestResult?.let { (ok, msg) ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) SuccessGreen else MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        OutlinedTextField(
                            value = openSubKey,
                            onValueChange = { openSubKey = it },
                            label = { Text(strings.openSubtitlesKeyLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setOpenSubtitlesApiKey(openSubKey)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = subdlKey,
                            onValueChange = { subdlKey = it },
                            label = { Text(strings.subdlKeyLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setSubdlApiKey(subdlKey)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.tmdbApiKeyLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ConnectionStatusBadge(
                                isChecking = testingTmdb,
                                status = tmdbTestResult,
                                isConfigured = tmdbKey.isNotBlank()
                            )
                        }
                        OutlinedTextField(
                            value = tmdbKey,
                            onValueChange = { tmdbKey = it },
                            label = { Text(strings.tmdbApiKeyLabel) },
                            singleLine = true,
                            trailingIcon = {
                                if (tmdbKey.isNotEmpty()) {
                                    IconButton(onClick = { tmdbKey = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null)
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setTmdbApiKey(tmdbKey)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    dismissKeyboard()
                                    container.setTmdbApiKey(tmdbKey)
                                    scope.launch { runTmdbTest(tmdbKey) }
                                },
                                enabled = !testingTmdb,
                                shape = ShapeTokens.Button
                            ) {
                                if (testingTmdb) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(strings.testConnection)
                                }
                            }
                            tmdbTestResult?.let { (ok, msg) ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) SuccessGreen else MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Button(
                            onClick = {
                                dismissKeyboard()
                                container.setGeminiApiKey(geminiKey)
                                container.setGeminiModel(geminiModel)
                                container.setOpenSubtitlesApiKey(openSubKey)
                                container.setSubdlApiKey(subdlKey)
                                container.setTmdbApiKey(tmdbKey)
                            },
                            shape = ShapeTokens.Button,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.save)
                        }
                    }
                }
            }

            // Card 3: TTS Gateway Server
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.ttsGatewaySection,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ConnectionStatusBadge(
                        isChecking = testingTts,
                        status = ttsTestResult,
                        isConfigured = ttsEndpoint.isNotBlank()
                    )
                }
                Spacer(modifier = Modifier.height(dimens.space8))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .jkhxGlassSurface(shape = ShapeTokens.Card)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space10)
                    ) {
                        Text(
                            text = strings.ttsGatewayDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = ttsEndpoint,
                            onValueChange = { ttsEndpoint = it },
                            label = { Text(strings.ttsGatewayEndpointLabel) },
                            singleLine = true,
                            trailingIcon = {
                                if (ttsEndpoint.isNotEmpty()) {
                                    IconButton(onClick = { ttsEndpoint = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null)
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setTtsGatewayEndpoint(ttsEndpoint)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ttsKey,
                            onValueChange = { ttsKey = it },
                            label = { Text(strings.ttsGatewayKeyLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setTtsGatewayApiKey(ttsKey)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    dismissKeyboard()
                                    container.setTtsGatewayEndpoint(ttsEndpoint)
                                    container.setTtsGatewayApiKey(ttsKey)
                                    scope.launch {
                                        testingTts = true
                                        ttsTestResult = null
                                        val start = currentTimeMillis()
                                        val bytes = container.ttsGatewayClient.synthesize(
                                            endpoint = ttsEndpoint,
                                            apiKey = ttsKey,
                                            text = "Xin chào, đây là giọng đọc thử nghiệm.",
                                            voiceId = container.getTtsVoiceId(),
                                            speechRate = 1.0
                                        )
                                        val elapsed = currentTimeMillis() - start
                                        if (bytes != null && bytes.isNotEmpty()) {
                                            ttsTestResult = true to "${strings.ttsGatewayTestOk} (${bytes.size} bytes, ${elapsed}ms)"
                                            PlatformTts.playAudioBytes(bytes)
                                        } else {
                                            ttsTestResult = false to "${strings.ttsGatewayTestFail} (${elapsed}ms)"
                                        }
                                        testingTts = false
                                    }
                                },
                                enabled = !testingTts,
                                shape = ShapeTokens.Button
                            ) {
                                if (testingTts) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(strings.ttsGatewayTestBtn)
                                }
                            }
                            ttsTestResult?.let { (ok, msg) ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) SuccessGreen else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                dismissKeyboard()
                                container.setTtsGatewayEndpoint(ttsEndpoint)
                                container.setTtsGatewayApiKey(ttsKey)
                            },
                            shape = ShapeTokens.Button,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.save)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusBadge(
    isChecking: Boolean,
    status: Pair<Boolean, String>?,
    isConfigured: Boolean
) {
    val strings = LocalAppStrings.current
    val (bgColor, textColor, label) = when {
        isChecking -> Triple(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            MaterialTheme.colorScheme.primary,
            strings.loading
        )
        status != null && status.first -> Triple(
            SuccessGreen.copy(alpha = 0.18f),
            SuccessGreen,
            strings.serverOnline
        )
        status != null && !status.first -> Triple(
            MaterialTheme.colorScheme.error.copy(alpha = 0.18f),
            MaterialTheme.colorScheme.error,
            strings.serverOffline
        )
        isConfigured -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Đã lưu"
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            "—"
        )
    }

    Surface(
        shape = ShapeTokens.SmallPill,
        color = bgColor,
        modifier = Modifier.clip(ShapeTokens.SmallPill)
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
