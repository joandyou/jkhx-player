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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.ui.components.glass.jkhxGlassSurface
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import com.jkhx.player.shared.ui.theme.SuccessGreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    var voiceoverRate by remember { mutableStateOf(container.getVoiceoverRate()) }
    var testingGemini by remember { mutableStateOf(false) }
    var geminiTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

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
                Text(
                    text = strings.directStreamingSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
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
                Text(
                    text = strings.aiServicesSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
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
                            Text(strings.voiceoverRateLabel, style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    val next = (((voiceoverRate * 10).roundToInt()) - 1).coerceIn(5, 20)
                                    voiceoverRate = next / 10.0
                                    container.setVoiceoverRate(voiceoverRate)
                                }) { Text("-") }
                                Text("${voiceoverRate}x", style = MaterialTheme.typography.labelLarge)
                                TextButton(onClick = {
                                    val next = (((voiceoverRate * 10).roundToInt()) + 1).coerceIn(5, 20)
                                    voiceoverRate = next / 10.0
                                    container.setVoiceoverRate(voiceoverRate)
                                }) { Text("+") }
                            }
                        }

                        Button(
                            onClick = {
                                dismissKeyboard()
                                container.setGeminiApiKey(geminiKey)
                                container.setGeminiModel(geminiModel)
                                container.setOpenSubtitlesApiKey(openSubKey)
                                container.setSubdlApiKey(subdlKey)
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
