package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.logging.LogPlatform
import com.jkhx.player.shared.sync.PlatformGoogleAuth
import com.jkhx.player.shared.ui.i18n.AppLanguage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import com.jkhx.player.shared.ui.theme.SharedThemeMode
import com.jkhx.player.shared.ui.theme.SuccessGreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    container: JkhxAppContainer,
    appVersion: String,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val currentTheme by container.themeMode.collectAsState()
    val currentLanguage by container.language.collectAsState()
    val showAdult by container.showAdult.collectAsState()

    var geminiKey by remember { mutableStateOf(container.getGeminiApiKey()) }
    var geminiModel by remember { mutableStateOf(container.getGeminiModel()) }
    var openSubKey by remember { mutableStateOf(container.getOpenSubtitlesApiKey()) }
    var subdlKey by remember { mutableStateOf(container.getSubdlApiKey()) }
    var voiceoverRate by remember { mutableStateOf(container.getVoiceoverRate()) }
    var testingGemini by remember { mutableStateOf(false) }
    var geminiTestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var googleClientId by remember { mutableStateOf(container.getGoogleClientId()) }
    var googleEmail by remember { mutableStateOf(container.getGoogleEmail()) }
    var syncStatus by remember { mutableStateOf(container.getLastSyncSummary()) }
    var isSyncing by remember { mutableStateOf(false) }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { dismissKeyboard() })
            }
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = dimens.space16, vertical = dimens.space12)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(dimens.space16),
            verticalArrangement = Arrangement.spacedBy(dimens.space16)
        ) {
            // Appearance
            item {
                Text(
                    text = strings.appearanceSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Card(
                    shape = ShapeTokens.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space12)
                    ) {
                        Text(strings.themeLabel, style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(dimens.space8),
                            verticalArrangement = Arrangement.spacedBy(dimens.space6)
                        ) {
                            val themes = listOf(
                                SharedThemeMode.DARK to strings.themeDark,
                                SharedThemeMode.LIGHT to strings.themeLight,
                                SharedThemeMode.NIGHT_BLUE to strings.themeNightBlue,
                                SharedThemeMode.CINEMA_WARM to strings.themeCinemaWarm
                            )
                            themes.forEach { (mode, label) ->
                                FilterChip(
                                    selected = currentTheme == mode,
                                    onClick = { container.setThemeMode(mode) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Text(strings.languageLabel, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(dimens.space8)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = currentLanguage == lang,
                                    onClick = { container.setLanguage(lang) },
                                    label = { Text(lang.displayName) }
                                )
                            }
                        }
                    }
                }
            }

            // Content
            item {
                Text(
                    text = strings.contentSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Card(
                    shape = ShapeTokens.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.showAdultTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                strings.showAdultSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.subText
                            )
                        }
                        Switch(
                            checked = showAdult,
                            onCheckedChange = { container.setShowAdult(it) }
                        )
                    }
                }
            }

            // AI Services & Subtitles
            item {
                Text(
                    text = strings.aiServicesSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Card(
                    shape = ShapeTokens.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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

            // Cloud Sync (Google Drive)
            item {
                Text(
                    text = strings.cloudSyncSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Card(
                    shape = ShapeTokens.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimens.space16),
                        verticalArrangement = Arrangement.spacedBy(dimens.space10)
                    ) {
                        OutlinedTextField(
                            value = googleClientId,
                            onValueChange = { googleClientId = it },
                            label = { Text(strings.googleClientIdLabel) },
                            placeholder = { Text(strings.googleClientIdHint) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                container.setGoogleClientId(googleClientId)
                                dismissKeyboard()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (googleEmail.isBlank()) {
                            Text(strings.googleNotSignedIn, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
                            Button(
                                onClick = {
                                    dismissKeyboard()
                                    container.setGoogleClientId(googleClientId)
                                    scope.launch {
                                        isSyncing = true
                                        val res = PlatformGoogleAuth.signIn(googleClientId)
                                        res.onSuccess { auth ->
                                            container.saveGoogleAuth(auth.email, auth.accessToken, auth.refreshToken)
                                            googleEmail = auth.email
                                            syncStatus = "${strings.googleSignedInAs}: ${auth.email}"
                                        }.onFailure { err ->
                                            syncStatus = "${strings.errorPrefix}: ${err.message}"
                                        }
                                        isSyncing = false
                                    }
                                },
                                enabled = !isSyncing,
                                shape = ShapeTokens.Button,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(strings.googleSignIn)
                            }
                        } else {
                            Text(
                                text = "${strings.googleSignedInAs}: $googleEmail",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SuccessGreen
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(dimens.space8)
                            ) {
                                Button(
                                    onClick = {
                                        dismissKeyboard()
                                        container.setGoogleClientId(googleClientId)
                                        scope.launch {
                                            isSyncing = true
                                            val result = container.driveSyncService.syncNow(
                                                database = container.database,
                                                pluginManager = container.pluginManager,
                                                clientId = container.getGoogleClientId(),
                                                accessToken = container.getGoogleAccessToken(),
                                                refreshToken = container.getGoogleRefreshToken(),
                                                onTokenRefreshed = { newToken -> container.updateGoogleAccessToken(newToken) }
                                            )
                                            syncStatus = result.message
                                            container.setLastSyncSummary(result.message)
                                            isSyncing = false
                                        }
                                    },
                                    enabled = !isSyncing,
                                    shape = ShapeTokens.Button,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isSyncing) strings.googleSyncing else strings.googleSyncNow)
                                }
                                OutlinedButton(
                                    onClick = {
                                        container.signOutGoogle()
                                        googleEmail = ""
                                        syncStatus = ""
                                    },
                                    enabled = !isSyncing,
                                    shape = ShapeTokens.Button
                                ) {
                                    Text(strings.googleSignOut)
                                }
                            }
                        }

                        if (syncStatus.isNotBlank()) {
                            Text(syncStatus, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
                        }
                    }
                }
            }

            // Developer & Diagnostics
            item {
                Text(
                    text = strings.developerSection,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Card(
                    shape = ShapeTokens.Card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenDiagnostics)
                                .padding(dimens.space16),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(dimens.space12)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.openDiagnosticsTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    strings.openDiagnosticsSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.subText
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = semantic.subText
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = dimens.space16, vertical = dimens.space12),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.appVersionLabel, style = MaterialTheme.typography.bodyMedium, color = semantic.subText)
                            Text(
                                text = "v$appVersion (${LogPlatform.platformName()})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}
