package com.chomu.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chomu.app.BuildConfig
import com.chomu.app.ChomuApplication
import com.chomu.app.accessibility.ChomuAccessibilityService
import com.chomu.app.core.AppSettings
import com.chomu.app.core.AppUpdateChecker
import com.chomu.app.core.UpdateInfo
import com.chomu.app.overlay.FloatingOrbService
import com.chomu.app.service.McpService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: ChomuApplication) {
    val settings by app.prefs.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(settings.userName) { mutableStateOf(settings.userName) }
    var geminiInput by rememberSaveable { mutableStateOf("") }
    var cartesiaInput by rememberSaveable { mutableStateOf("") }
    var textModel by remember(settings.geminiTextModel) { mutableStateOf(settings.geminiTextModel) }
    var liveModel by remember(settings.geminiLiveModel) { mutableStateOf(settings.geminiLiveModel) }
    var geminiVoice by remember(settings.geminiVoice) { mutableStateOf(settings.geminiVoice) }
    var cartesiaModel by remember(settings.cartesiaModel) { mutableStateOf(settings.cartesiaModel) }
    var cartesiaVoice by remember(settings.cartesiaVoiceId) { mutableStateOf(settings.cartesiaVoiceId) }
    var customInstructions by remember(settings.customInstructions) { mutableStateOf(settings.customInstructions) }

    var screenOn by remember { mutableStateOf(ChomuAccessibilityService.instance != null) }
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var orbOn by remember { mutableStateOf(FloatingOrbService.running) }
    var mcpOn by remember { mutableStateOf(McpService.running) }

    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                app.prefs.refresh()
                screenOn = ChomuAccessibilityService.instance != null
                overlayAllowed = Settings.canDrawOverlays(context)
                orbOn = FloatingOrbService.running
                mcpOn = McpService.running
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        toast(context, if (granted) "Notifications allowed." else "Notifications are off; enable them in system settings.")
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ChomuAmber)

        // --- Profile & language ---
        SectionCard(title = "Profile & language") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Your name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            Button(onClick = { app.prefs.setUserName(name); toast(context, "Name saved.") }) { Text("Save name") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Auto", "en" to "English", "hi" to "Hindi", "hinglish" to "Hinglish").forEach { (code, label) ->
                    FilterChip(
                        selected = settings.language == code,
                        onClick = { app.prefs.setLanguage(code) },
                        label = { Text(label) },
                        colors = filterColors()
                    )
                }
            }
        }

        // --- AI keys & models ---
        SectionCard(title = "AI keys & models") {
            Text("Keys are encrypted with an Android Keystore AES-GCM key and excluded from backups.", style = MaterialTheme.typography.labelSmall, color = ChomuMuted)
            OutlinedTextField(
                value = geminiInput,
                onValueChange = { geminiInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini API key") },
                placeholder = { Text(if (settings.hasGeminiKey) "Saved: ${settings.geminiKeyHint}" else "Paste a Gemini API key", color = ChomuMuted) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (geminiInput.isBlank()) toast(context, "Paste a key first.") else {
                        app.prefs.setGeminiKey(geminiInput)
                        geminiInput = ""
                        toast(context, "Gemini key saved.")
                    }
                }) { Text("Save Gemini key") }
                if (settings.hasGeminiKey) {
                    OutlinedButton(onClick = { app.prefs.setGeminiKey(""); toast(context, "Gemini key removed.") }) { Text("Remove") }
                }
            }

            OutlinedTextField(
                value = cartesiaInput,
                onValueChange = { cartesiaInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Cartesia API key (optional neural voice)") },
                placeholder = { Text(if (settings.hasCartesiaKey) "Saved: ${settings.cartesiaKeyHint}" else "Not set — system TTS is used", color = ChomuMuted) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (cartesiaInput.isBlank()) toast(context, "Paste a key first.") else {
                        app.prefs.setCartesiaKey(cartesiaInput)
                        cartesiaInput = ""
                        toast(context, "Cartesia key saved.")
                    }
                }) { Text("Save Cartesia key") }
                if (settings.hasCartesiaKey) {
                    OutlinedButton(onClick = { app.prefs.setCartesiaKey(""); toast(context, "Cartesia key removed.") }) { Text("Remove") }
                }
            }

            OutlinedTextField(
                value = textModel,
                onValueChange = { textModel = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini text model") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            OutlinedTextField(
                value = liveModel,
                onValueChange = { liveModel = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini Live model") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            OutlinedTextField(
                value = geminiVoice,
                onValueChange = { geminiVoice = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Gemini Live voice (e.g. Kore, Puck, Aoede)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            OutlinedTextField(
                value = cartesiaModel,
                onValueChange = { cartesiaModel = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Cartesia model") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            OutlinedTextField(
                value = cartesiaVoice,
                onValueChange = { cartesiaVoice = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Cartesia voice ID") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            OutlinedTextField(
                value = customInstructions,
                onValueChange = { customInstructions = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Custom instructions") },
                shape = RoundedCornerShape(14.dp),
                colors = settingsFieldColors()
            )
            Button(onClick = {
                app.prefs.setGeminiTextModel(textModel)
                app.prefs.setGeminiLiveModel(liveModel)
                app.prefs.setGeminiVoice(geminiVoice)
                app.prefs.setCartesiaModel(cartesiaModel)
                app.prefs.setCartesiaVoice(cartesiaVoice)
                app.prefs.setCustomInstructions(customInstructions)
                toast(context, "Model settings saved.")
            }) { Text("Save model settings") }
        }

        // --- Voice ---
        SectionCard(title = "Voice") {
            Text("Speaking engine", style = MaterialTheme.typography.labelMedium, color = ChomuMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Auto", "system" to "System TTS", "cartesia" to "Cartesia").forEach { (code, label) ->
                    FilterChip(
                        selected = settings.ttsEngine == code,
                        onClick = { app.prefs.setTtsEngine(code) },
                        label = { Text(label) },
                        colors = filterColors()
                    )
                }
            }
            ToggleRow(
                label = "Speak replies aloud",
                checked = settings.speakReplies,
                onChange = { app.prefs.setSpeakReplies(it) }
            )
            ToggleRow(
                label = "Let Live call use phone tools",
                checked = settings.liveToolsEnabled,
                onChange = { app.prefs.setLiveToolsEnabled(it) }
            )
        }

        // --- Permissions ---
        SectionCard(title = "Permissions & floating orb") {
            Text(
                if (screenOn) "Screen Control: ON" else "Screen Control: OFF",
                color = if (screenOn) ChomuGreen else ChomuRed,
                style = MaterialTheme.typography.labelLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openAccessibilitySettings(context) }) { Text("Open Accessibility") }
            }
            Text(
                "On Android 13+, sideloaded builds may need App info → ⋮ → Allow restricted settings first.",
                style = MaterialTheme.typography.labelSmall, color = ChomuMuted
            )
            Text(
                if (overlayAllowed) "Display over other apps: ON" else "Display over other apps: OFF",
                color = if (overlayAllowed) ChomuGreen else ChomuMuted,
                style = MaterialTheme.typography.labelLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!overlayAllowed) {
                    OutlinedButton(onClick = { openOverlaySettings(context) }) { Text("Allow overlay") }
                } else if (orbOn) {
                    OutlinedButton(onClick = {
                        FloatingOrbService.stop(context)
                        orbOn = false
                        toast(context, "Floating orb hidden.")
                    }) { Text("Hide orb") }
                } else {
                    Button(onClick = {
                        FloatingOrbService.start(context)
                        orbOn = true
                        toast(context, "Floating orb shown.")
                    }) { Text("Show floating orb") }
                }
            }
            val notifGranted = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            Text(
                if (notifGranted) "Notifications: allowed" else "Notifications: not allowed",
                color = if (notifGranted) ChomuGreen else ChomuMuted,
                style = MaterialTheme.typography.labelLarge
            )
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 && !notifGranted) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openNotificationSettings(context)
                }
            }) { Text("Notification settings") }
        }

        // --- MCP bridge ---
        SectionCard(title = "MCP bridge (loopback only)") {
            Text(
                if (mcpOn) "Bridge: RUNNING on 127.0.0.1:${if (McpService.boundPort > 0) McpService.boundPort else settings.mcpPort}" else "Bridge: stopped",
                color = if (mcpOn) ChomuGreen else ChomuMuted,
                style = MaterialTheme.typography.labelLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mcpOn) {
                    OutlinedButton(onClick = {
                        McpService.stop(context)
                        scope.launch { delay(250); mcpOn = McpService.running }
                    }) { Text("Stop bridge") }
                } else {
                    Button(onClick = {
                        McpService.start(context)
                        scope.launch {
                            delay(600)
                            mcpOn = McpService.running
                            if (mcpOn) toast(context, "MCP bridge started.") else toast(context, "Could not start bridge.")
                        }
                    }) { Text("Start bridge") }
                }
            }
            val endpoint = "http://127.0.0.1:${if (mcpOn && McpService.boundPort > 0) McpService.boundPort else settings.mcpPort}/mcp"
            Text("Endpoint: $endpoint", style = MaterialTheme.typography.bodySmall, color = ChomuText)
            Text("Bearer token:", style = MaterialTheme.typography.labelMedium, color = ChomuMuted)
            Text(settings.mcpToken, style = MaterialTheme.typography.bodySmall, color = ChomuText, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { copyToClipboard(context, "CHOMU MCP token", settings.mcpToken) }) { Text("Copy token") }
                OutlinedButton(onClick = {
                    val token = app.prefs.rotateMcpToken()
                    copyToClipboard(context, "CHOMU MCP token", token)
                    toast(context, "Token rotated and copied. Restart the bridge if it is running.")
                }) { Text("Rotate token") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Port: ${settings.mcpPort}", style = MaterialTheme.typography.bodySmall, color = ChomuText)
                OutlinedButton(onClick = { app.prefs.setMcpPort(settings.mcpPort - 1) }) { Text("-") }
                OutlinedButton(onClick = { app.prefs.setMcpPort(settings.mcpPort + 1) }) { Text("+") }
            }
            Text("Binds 127.0.0.1 only and requires the bearer token on every /mcp request.", style = MaterialTheme.typography.labelSmall, color = ChomuMuted)
        }

        // --- Data ---
        SectionCard(title = "Data") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { app.controller.clearChat(); toast(context, "Chat history cleared.") }) { Text("Clear chat") }
                OutlinedButton(onClick = { app.db.clearFacts(); toast(context, "All memories cleared.") }) { Text("Clear memories") }
            }
        }

        // --- Updates ---
        SectionCard(title = "Updates") {
            Text("Installed: CHOMU v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = ChomuText)
            Button(enabled = !checkingUpdate, onClick = {
                checkingUpdate = true
                updateMsg = null
                scope.launch {
                    val result = AppUpdateChecker.check(BuildConfig.VERSION_NAME)
                    checkingUpdate = false
                    result.onSuccess { info ->
                        updateInfo = info
                        updateMsg = if (info == null) "You are on the latest version." else "Update available: ${info.versionTag} — ${info.title}"
                    }.onFailure { updateMsg = "Update check failed: ${it.message ?: "network error"}" }
                }
            }) { Text(if (checkingUpdate) "Checking…" else "Check for updates") }
            updateMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ChomuMuted) }
            updateInfo?.let { info ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { openUrl(context, info.releasePageUrl) }) { Text("Release page") }
                    info.apkUrl?.let { apk ->
                        Button(onClick = { openUrl(context, apk) }) { Text("Download APK") }
                    }
                }
            }
        }

        // --- About ---
        SectionCard(title = "About CHOMU") {
            Text(
                "CHOMU is an independent, clean-room Android voice and screen assistant. " +
                    "It talks with Gemini (your own key), speaks with Android TTS or Cartesia, controls the phone through Accessibility tools, and loads MIT-licensed skills from CHOMU-SKILLS with SHA-256 verification.",
                style = MaterialTheme.typography.bodySmall, color = ChomuMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openUrl(context, "https://github.com/akashtyagi534-tech/Chomu-new-ai-") }) { Text("GitHub") }
                OutlinedButton(onClick = { openUrl(context, "https://github.com/akashtyagi534-tech/CHOMU-SKILLS") }) { Text("Skills") }
                OutlinedButton(onClick = { openUrl(context, AppSettings.RELEASES_PAGE_URL) }) { Text("Releases") }
            }
            Text("MIT licensed · © 2027 CHOMU contributors", style = MaterialTheme.typography.labelSmall, color = ChomuMuted)
        }
        Spacer(Modifier.width(1.dp))
    }
}

@Composable
private fun settingsFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ChomuAmber,
    unfocusedBorderColor = Color(0xFF3A4478),
    focusedContainerColor = ChomuSurface,
    unfocusedContainerColor = ChomuSurface,
    cursorColor = ChomuAmber
)

@Composable
private fun filterColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = ChomuAmber.copy(alpha = 0.22f),
    selectedLabelColor = ChomuAmber,
    labelColor = ChomuText
)

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), color = ChomuText, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF241500),
                checkedTrackColor = ChomuAmber
            )
        )
    }
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun openAccessibilitySettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        .onFailure { toast(context, "Could not open Accessibility settings.") }
}

private fun openOverlaySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        )
    }.onFailure { toast(context, "Could not open overlay settings.") }
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent)
    }.onFailure { toast(context, "Could not open notification settings.") }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure { toast(context, "No browser available.") }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast(context, "$label copied.")
    }.onFailure { toast(context, "Could not copy.") }
}
