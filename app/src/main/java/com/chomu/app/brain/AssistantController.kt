package com.chomu.app.brain

import com.chomu.app.ChomuApplication
import com.chomu.app.core.ChatMessage
import com.chomu.app.core.PendingApproval
import com.chomu.app.core.ToolResult
import com.chomu.app.core.VoiceState
import com.chomu.app.voice.GeminiLiveClient
import com.chomu.app.voice.LiveListener
import com.chomu.app.voice.LiveProtocol
import com.chomu.app.voice.LiveToolCall
import com.chomu.app.voice.LiveToolResponse
import com.chomu.app.voice.PcmPlayer
import com.chomu.app.voice.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.DateFormat
import java.util.Date

/**
 * Central assistant orchestrator: chat routing, Gemini REST chat, Gemini Live calls,
 * tool execution with safety approvals and TTS playback. Exposes Compose-friendly flows.
 */
class AssistantController(private val app: ChomuApplication) {

    val prefs = app.prefs
    val db = app.db
    val skills = app.skills
    val safety = app.safety
    private val tools = app.toolExecutor
    private val gemini = GeminiClient(prefs)
    val voice = VoiceEngine(app, prefs)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json { ignoreUnknownKeys = true }

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _liveActive = MutableStateFlow(false)
    val liveActive: StateFlow<Boolean> = _liveActive

    private val _liveInput = MutableStateFlow("")
    val liveInput: StateFlow<String> = _liveInput

    private val _liveOutput = MutableStateFlow("")
    val liveOutput: StateFlow<String> = _liveOutput

    private val _pendingApproval = MutableStateFlow<PendingApproval?>(null)
    val pendingApproval: StateFlow<PendingApproval?> = _pendingApproval

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

    private var liveClient: GeminiLiveClient? = null
    private val liveInputBuf = StringBuilder()
    private val liveOutputBuf = StringBuilder()
    private val liveTurnInput = StringBuilder()

    init {
        _messages.value = db.recentMessages(40)
    }

    fun buildSystemPrompt(): String {
        val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
        return Persona.build(prefs.state.value, db.listFacts(20), skills.promptContext(), now)
    }

    private fun appendMessage(role: String, text: String, toolName: String? = null, persist: Boolean = true) {
        val msg = ChatMessage(role = role, text = text, toolName = toolName)
        _messages.value = (_messages.value + msg).takeLast(100)
        if (persist) db.addMessage(role, text, toolName)
    }

    suspend fun submit(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty() || _busy.value) return ""
        _lastError.value = null
        appendMessage("user", text)
        _busy.value = true
        _voiceState.value = VoiceState.THINKING
        var reply = ""
        try {
            val pending = safety.current()
            if (pending != null) {
                if (safety.isNegative(text)) {
                    safety.cancel()
                    _pendingApproval.value = null
                    reply = "Cancelled. Nothing was done."
                } else if (safety.isAffirmative(text)) {
                    val result = tools.executeApproved(pending.id)
                    _pendingApproval.value = null
                    reply = result.message
                } else {
                    safety.cancel()
                    _pendingApproval.value = null
                    reply = handleRouted(text)
                }
            } else {
                reply = handleRouted(text)
            }
        } catch (t: Throwable) {
            _lastError.value = t.message ?: t.javaClass.simpleName
            reply = "Something went wrong: ${t.message ?: t.javaClass.simpleName}"
        }
        _busy.value = false
        appendMessage("assistant", reply)
        db.logActivity("chat", text.take(80))
        if (prefs.state.value.speakReplies && !_liveActive.value) {
            _voiceState.value = VoiceState.SPEAKING
            runCatching { voice.speak(reply) }
        }
        _voiceState.value = VoiceState.IDLE
        return reply
    }

    private suspend fun handleRouted(text: String): String {
        return when (val action = CommandRouter.route(text)) {
            is RoutedAction.Chat -> chatWithGemini()
            is RoutedAction.OpenApp -> runTool("open_app", mapOf("app" to action.app))
            is RoutedAction.TapText -> runTool("tap_text", mapOf("target" to action.target))
            is RoutedAction.TapNumber -> runTool("tap_number", mapOf("number" to action.number))
            RoutedAction.ShowNumbers -> runTool("show_numbers", emptyMap())
            is RoutedAction.TypeText -> runTool("type_text", mapOf("text" to action.text, "submit" to action.submit))
            is RoutedAction.GlobalAction -> runTool("global_action", mapOf("action" to action.action))
            is RoutedAction.Scroll -> runTool("scroll", mapOf("direction" to action.direction))
            is RoutedAction.Flash -> runTool("flash_toggle", if (action.enable == null) emptyMap() else mapOf("enable" to action.enable))
            is RoutedAction.SaveMemory -> {
                val res = tools.execute("save_memory", mapOf("key" to action.key, "value" to action.value))
                if (res.ok) "Remembered: ${action.value}" else res.message
            }
            is RoutedAction.SearchMemory -> runTool("search_memory", mapOf("query" to action.query))
            is RoutedAction.Speak -> action.text
        }
    }

    private suspend fun runTool(name: String, args: Map<String, Any?>): String {
        val result = tools.execute(name, args)
        if (result.needsConfirmation) _pendingApproval.value = safety.current()
        return result.message
    }

    private suspend fun chatWithGemini(): String {
        if (prefs.geminiKey().isNullOrBlank()) {
            return "I can already open apps, tap, type and more without a key. For open conversation, add a free Gemini API key in Settings → AI keys. " +
                "Try: \"open YouTube\", \"tap Search\", or \"remember my name is …\"."
        }
        val history = db.recentMessages(20)
        val result = gemini.generate(history, buildSystemPrompt())
        return result.getOrElse { e ->
            val msg = e.message ?: "network error"
            _lastError.value = msg
            "I couldn't reach Gemini: $msg"
        }
    }

    fun clearChat() {
        db.clearMessages()
        _messages.value = emptyList()
    }

    // ---- Safety approvals from the UI ----

    fun approvePending() {
        val pending = safety.current() ?: run {
            _pendingApproval.value = null
            return
        }
        _pendingApproval.value = null
        scope.launch {
            appendMessage("user", "yes")
            _busy.value = true
            _voiceState.value = VoiceState.THINKING
            val result = tools.executeApproved(pending.id)
            _busy.value = false
            appendMessage("assistant", result.message)
            db.logActivity("approval", pending.tool)
            if (_liveActive.value) {
                liveClient?.sendClientText("User confirmed. Tool ${pending.tool} returned ok=${result.ok}: ${result.message}")
            }
            if (prefs.state.value.speakReplies && !_liveActive.value) {
                _voiceState.value = VoiceState.SPEAKING
                runCatching { voice.speak(result.message) }
            }
            _voiceState.value = VoiceState.IDLE
        }
    }

    fun cancelPending() {
        val hadPending = safety.cancel()
        _pendingApproval.value = null
        if (hadPending) {
            appendMessage("assistant", "Cancelled. Nothing was done.")
            if (_liveActive.value) liveClient?.sendClientText("The user declined the action. Nothing was executed.")
        }
    }

    // ---- Gemini Live ----

    fun startLiveCall() {
        if (_liveActive.value) return
        _lastError.value = null
        if (prefs.geminiKey().isNullOrBlank()) {
            _lastError.value = "Add a Gemini API key in Settings → AI keys before starting a Live call."
            _liveActive.value = false
            _voiceState.value = VoiceState.IDLE
            return
        }
        _liveInput.value = ""
        _liveOutput.value = ""
        liveInputBuf.setLength(0)
        liveOutputBuf.setLength(0)
        liveTurnInput.setLength(0)
        _liveActive.value = true
        val player = PcmPlayer(LiveProtocol.OUTPUT_SAMPLE_RATE)
        val client = GeminiLiveClient(app, prefs, player, object : LiveListener {
            override fun onState(state: VoiceState) {
                if (state == VoiceState.LISTENING) liveTurnInput.setLength(0)
                _voiceState.value = state
            }

            override fun onInputTranscript(text: String) {
                liveInputBuf.append(text)
                liveTurnInput.append(text)
                _liveInput.value = liveInputBuf.toString()
                handleLiveApprovalTranscript()
            }

            override fun onOutputTranscript(text: String) {
                liveOutputBuf.append(text)
                _liveOutput.value = liveOutputBuf.toString()
            }

            override fun onToolCalls(calls: List<LiveToolCall>) {
                scope.launch { dispatchLiveToolCalls(calls) }
            }

            override fun onError(message: String) {
                _lastError.value = message
            }

            override fun onClosed() {
                _voiceState.value = VoiceState.IDLE
                _liveActive.value = false
                persistLiveTranscripts()
                liveClient = null
            }
        })
        liveClient = client
        client.start()
    }

    /** Lets the user say "yes" / "no" during a Live call to settle a pending confirmation. */
    private fun handleLiveApprovalTranscript() {
        val pending = safety.current() ?: return
        val said = liveTurnInput.toString().trim()
        if (said.isEmpty()) return
        if (safety.isNegative(said)) {
            if (safety.consume(pending.id) != null) {
                _pendingApproval.value = null
                db.logActivity("live_approval", "cancelled:${pending.tool}")
                liveClient?.sendClientText("The user declined the action. Nothing was executed.")
            }
            liveTurnInput.setLength(0)
        } else if (safety.isAffirmative(said)) {
            val consumed = safety.consume(pending.id) ?: return
            _pendingApproval.value = null
            liveTurnInput.setLength(0)
            scope.launch {
                val result = tools.executePending(consumed)
                db.logActivity("live_approval", "approved:${consumed.tool}")
                liveClient?.sendClientText(
                    "User confirmed. Tool ${consumed.tool} returned ok=${result.ok}: ${result.message}"
                )
            }
        }
    }

    private suspend fun dispatchLiveToolCalls(calls: List<LiveToolCall>) {
        val responses = ArrayList<LiveToolResponse>()
        for (call in calls) {
            val argsObj: JsonObject = runCatching {
                json.parseToJsonElement(call.argsJson) as JsonObject
            }.getOrDefault(JsonObject(emptyMap()))
            val args = tools.parseArgsFromJson(argsObj)
            val result = tools.execute(call.name, args)
            if (result.needsConfirmation) _pendingApproval.value = safety.current()
            responses += LiveToolResponse(call.id, call.name, resultToJsonObject(result))
        }
        liveClient?.sendToolResponses(responses)
    }

    private fun resultToJsonObject(result: ToolResult): String =
        buildJsonObject {
            put("ok", result.ok)
            put("message", result.message)
            if (result.needsConfirmation) put("needs_confirmation", true)
        }.toString()

    fun stopLiveCall() {
        liveClient?.stop()
        liveClient = null
        _liveActive.value = false
        _voiceState.value = VoiceState.IDLE
        voice.stop()
        persistLiveTranscripts()
    }

    private fun persistLiveTranscripts() {
        val input = liveInputBuf.toString().trim()
        val output = liveOutputBuf.toString().trim()
        if (input.isNotEmpty() || output.isNotEmpty()) {
            if (input.isNotEmpty()) {
                val msg = ChatMessage(role = "user", text = input)
                _messages.value = (_messages.value + msg).takeLast(100)
                db.addMessage("user", input)
            }
            if (output.isNotEmpty()) {
                val msg = ChatMessage(role = "assistant", text = output)
                _messages.value = (_messages.value + msg).takeLast(100)
                db.addMessage("assistant", output)
            }
        }
        liveInputBuf.setLength(0)
        liveOutputBuf.setLength(0)
        liveTurnInput.setLength(0)
    }

    fun speakNow(text: String) {
        if (text.isBlank()) return
        scope.launch {
            voice.stop()
            _voiceState.value = VoiceState.SPEAKING
            runCatching { voice.speak(text) }
            _voiceState.value = VoiceState.IDLE
        }
    }

    fun shutdown() {
        stopLiveCall()
        voice.shutdown()
    }
}
