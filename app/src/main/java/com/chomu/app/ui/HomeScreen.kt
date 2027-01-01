package com.chomu.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chomu.app.ChomuApplication
import com.chomu.app.accessibility.ChomuAccessibilityService
import com.chomu.app.core.AppSettings
import com.chomu.app.core.ChatMessage
import com.chomu.app.core.PendingApproval
import com.chomu.app.core.VoiceState
import com.chomu.app.service.VoiceCallService
import com.chomu.app.voice.SpeechInput
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(app: ChomuApplication, onOpenSettings: () -> Unit) {
    val controller = app.controller
    val messages by controller.messages.collectAsStateWithLifecycle()
    val voiceState by controller.voiceState.collectAsStateWithLifecycle()
    val busy by controller.busy.collectAsStateWithLifecycle()
    val liveActive by controller.liveActive.collectAsStateWithLifecycle()
    val liveInput by controller.liveInput.collectAsStateWithLifecycle()
    val liveOutput by controller.liveOutput.collectAsStateWithLifecycle()
    val pending by controller.pendingApproval.collectAsStateWithLifecycle()
    val lastError by controller.lastError.collectAsStateWithLifecycle()
    val settings by app.prefs.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    var speechError by remember { mutableStateOf<String?>(null) }
    var screenOn by remember { mutableStateOf(ChomuAccessibilityService.instance != null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                app.prefs.refresh()
                screenOn = ChomuAccessibilityService.instance != null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val speech = remember {
        SpeechInput(
            context = context,
            onPartial = { input = it },
            onResult = { input = it },
            onError = { speechError = it }
        )
    }
    DisposableEffect(Unit) { onDispose { speech.destroy() } }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) VoiceCallService.start(context)
        else speechError = "Microphone permission is needed for a Live call."
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (speech.available()) {
                speechError = null
                speech.start(languageTagFor(settings.language))
            } else {
                speechError = "Speech recognition is not available on this device."
            }
        } else {
            speechError = "Microphone permission is needed for voice input."
        }
    }

    fun hasMic(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        input = ""
        speechError = null
        scope.launch { controller.submit(text) }
    }

    fun onMicTap() {
        if (!hasMic()) {
            speechLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (speech.available()) {
            speechError = null
            speech.start(languageTagFor(settings.language))
        } else {
            speechError = "Speech recognition is not available on this device."
        }
    }

    fun onLiveTap() {
        if (liveActive) {
            VoiceCallService.stop(context)
            controller.stopLiveCall()
        } else if (hasMic()) {
            VoiceCallService.start(context)
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(messages.size, pending, liveActive) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) runCatching { listState.animateScrollToItem(total - 1) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("CHOMU", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ChomuAmber)
                Text(
                    if (settings.userName.isBlank()) "Your on-device voice & screen companion"
                    else "Hi ${settings.userName.take(24)} · ready when you are",
                    style = MaterialTheme.typography.labelMedium, color = ChomuMuted
                )
            }
            StatusChip("Screen", screenOn)
            Spacer(Modifier.width(6.dp))
            StatusChip("Key", settings.hasGeminiKey)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChomuOrb(state = voiceState, size = 92.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(voiceLabel(voiceState), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ChomuText)
                Text(
                    if (liveActive) "Live call is on — speak naturally." else "Type, tap the mic, or start a Live call.",
                    style = MaterialTheme.typography.bodySmall, color = ChomuMuted
                )
                Button(
                    onClick = { onLiveTap() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (liveActive) ChomuRed else ChomuViolet,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(
                        if (liveActive) Icons.Rounded.CallEnd else Icons.Rounded.Call,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (liveActive) "End Live call" else "Start Live call")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            if (!settings.hasGeminiKey) {
                item(key = "setup") { SetupCard(settings, screenOn, onOpenSettings) }
            }
            pending?.let { p ->
                item(key = "approval") { ApprovalCard(p, onConfirm = { controller.approvePending() }, onCancel = { controller.cancelPending() }) }
            }
            if (liveActive) {
                item(key = "live") { LiveCard(liveInput, liveOutput) }
            }
            lastError?.let { err ->
                item(key = "error") {
                    InfoCard(
                        text = err,
                        accent = ChomuRed,
                        actionLabel = if (err.contains("key", ignoreCase = true) || err.contains("Settings", ignoreCase = true)) "Open Settings" else null,
                        onAction = onOpenSettings
                    )
                }
            }
            if (messages.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "Try: \"open YouTube\", \"tap Search\", \"show numbers\", \"remember my name is …\" or start a Live call to talk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChomuMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)
                    )
                }
            }
            items(messages, key = { it.id }) { msg -> MessageBubble(msg) }
            item(key = "chips") {
                QuickChips { text ->
                    if (text.endsWith(" ")) {
                        input = text
                    } else {
                        input = ""
                        scope.launch { controller.submit(text) }
                    }
                }
            }
        }

        speechError?.let {
            Text(it, color = ChomuRed, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 4.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (busy) "Working…" else "Ask CHOMU…", color = ChomuMuted) },
                enabled = !busy,
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ChomuAmber,
                    unfocusedBorderColor = Color(0xFF3A4478),
                    focusedContainerColor = ChomuSurface,
                    unfocusedContainerColor = ChomuSurface,
                    cursorColor = ChomuAmber
                )
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { onMicTap() }, enabled = !busy && !liveActive) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice input", tint = ChomuAmber)
            }
            FilledIconButton(
                onClick = { send() },
                enabled = input.isNotBlank() && !busy,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ChomuAmber, contentColor = Color(0xFF241500))
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}

private fun languageTagFor(language: String): String = when (language) {
    "hi", "hinglish" -> "hi-IN"
    else -> "en-IN"
}

private fun voiceLabel(state: VoiceState): String = when (state) {
    VoiceState.IDLE -> "Ready"
    VoiceState.LISTENING -> "Listening…"
    VoiceState.THINKING -> "Thinking…"
    VoiceState.SPEAKING -> "Speaking…"
    VoiceState.ERROR -> "Something went wrong"
}

@Composable
private fun SetupCard(settings: AppSettings, screenOn: Boolean, onOpenSettings: () -> Unit) {
    SectionCard(title = "Quick start") {
        SetupLine(settings.hasGeminiKey, "Add a free Gemini API key for chat & Live calls")
        SetupLine(screenOn, "Turn on CHOMU Screen Control in Accessibility")
        Text(
            "Everything except open conversation works offline. Keys are stored only on this phone in the Android Keystore.",
            style = MaterialTheme.typography.bodySmall, color = ChomuMuted
        )
        OutlinedButton(onClick = onOpenSettings) { Text("Open Settings") }
    }
}

@Composable
private fun SetupLine(done: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Rounded.Check else Icons.Rounded.Close,
            contentDescription = null,
            tint = if (done) ChomuGreen else ChomuMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (done) ChomuText else ChomuMuted)
    }
}

@Composable
private fun ApprovalCard(pending: PendingApproval, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ChomuAmber.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Confirm action", color = ChomuAmber, fontWeight = FontWeight.SemiBold)
            Text(pending.summary, color = ChomuText, style = MaterialTheme.typography.bodyMedium)
            Text(
                "Sensitive actions need your explicit yes. This request expires in under a minute.",
                color = ChomuMuted, style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = ChomuGreen, contentColor = Color(0xFF06281C))
                ) { Text("Yes, do it") }
                OutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun LiveCard(liveInput: String, liveOutput: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ChomuSurfaceHigh)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Live call", color = ChomuGreen, fontWeight = FontWeight.SemiBold)
            Text(
                "You: " + liveInput.takeLast(240).ifBlank { "…" },
                style = MaterialTheme.typography.bodySmall, color = ChomuText
            )
            Text(
                "CHOMU: " + liveOutput.takeLast(300).ifBlank { "…" },
                style = MaterialTheme.typography.bodySmall, color = ChomuMuted
            )
        }
    }
}

@Composable
private fun InfoCard(text: String, accent: Color, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, color = ChomuText, style = MaterialTheme.typography.bodySmall)
            if (actionLabel != null) {
                TextButton(onClick = onAction) { Text(actionLabel, color = accent) }
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val isUser = msg.role.equals("user", ignoreCase = true)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (isUser) 16.dp else 4.dp, bottomEnd = if (isUser) 4.dp else 16.dp))
                .background(if (isUser) ChomuAmber.copy(alpha = 0.18f) else ChomuSurface)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(msg.text, color = ChomuText, style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp)
        }
    }
}

@Composable
private fun QuickChips(onPick: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val chips = listOf(
            "open YouTube",
            "show numbers",
            "go back",
            "home",
            "remember my name is ",
            "what do you remember about me"
        )
        items(chips) { text ->
            AssistChip(
                onClick = { onPick(text) },
                label = { Text(text.trim(), style = MaterialTheme.typography.labelMedium) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = ChomuSurfaceHigh,
                    labelColor = ChomuText
                )
            )
        }
    }
    Spacer(Modifier.height(4.dp))
}
