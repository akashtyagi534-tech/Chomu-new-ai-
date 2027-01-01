package com.chomu.app.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.chomu.app.core.ChomuPrefs
import com.chomu.app.core.VoiceState
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.Base64
import java.util.concurrent.TimeUnit

interface LiveListener {
    fun onState(state: VoiceState)
    fun onInputTranscript(text: String)
    fun onOutputTranscript(text: String)
    fun onToolCalls(calls: List<LiveToolCall>)
    fun onError(message: String)
    fun onClosed()
}

/**
 * Full-duplex Gemini Live WebSocket session: streams 16 kHz mic frames up, plays 24 kHz
 * PCM down, upgrades to SPEAKING/LISTENING states and forwards tool calls.
 */
class GeminiLiveClient(
    private val context: Context,
    private val prefs: ChomuPrefs,
    private val player: PcmPlayer,
    private val listener: LiveListener
) {
    private val main = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private var webSocket: WebSocket? = null
    private var recorder: PcmRecorder? = null

    @Volatile
    private var active = false

    fun start() {
        if (active) return
        val key = prefs.geminiKey()
        if (key.isNullOrBlank()) {
            listener.onError("Add a Gemini API key in Settings first.")
            return
        }
        active = true
        val settings = prefs.state.value
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }
        listener.onState(VoiceState.THINKING)
        val request = Request.Builder().url(LiveProtocol.url(key)).build()
        webSocket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val systemPrompt = com.chomu.app.ChomuApplication.instance.buildSystemPrompt()
                val setup = LiveProtocol.buildSetup(
                    model = settings.geminiLiveModel,
                    systemPrompt = systemPrompt,
                    voiceName = settings.geminiVoice,
                    toolsEnabled = settings.liveToolsEnabled,
                    language = settings.language
                )
                webSocket.send(setup)
            }

            override fun onMessage(webSocket: WebSocket, text: String) = handleEvent(LiveProtocol.parseMessage(text))

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleEvent(LiveProtocol.parseMessage(bytes.utf8()))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!active) return
                val detail = response?.let { " (HTTP ${it.code})" } ?: ""
                fail("Live connection failed: ${t.message ?: t.javaClass.simpleName}$detail")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                shutdown()
            }
        })
    }

    private fun handleEvent(event: LiveEvent) {
        when (event) {
            LiveEvent.SetupComplete -> startMic()
            is LiveEvent.Audio -> {
                val pcm = runCatching { Base64.getDecoder().decode(event.pcmBase64) }.getOrNull() ?: return
                main.post {
                    listener.onState(VoiceState.SPEAKING)
                    player.write(pcm)
                }
            }
            is LiveEvent.InputTranscript -> main.post { listener.onInputTranscript(event.text) }
            is LiveEvent.OutputTranscript -> main.post { listener.onOutputTranscript(event.text) }
            LiveEvent.Interrupted -> main.post { player.flush() }
            LiveEvent.TurnComplete -> main.post {
                if (active) listener.onState(VoiceState.LISTENING)
            }
            is LiveEvent.ToolCalls -> main.post { listener.onToolCalls(event.calls) }
            is LiveEvent.GoAway -> main.post { listener.onError("Live session is rotating, reconnecting is recommended.") }
            is LiveEvent.ServerError -> fail("Live error: ${event.message}")
            LiveEvent.Unknown -> Unit
        }
    }

    private fun startMic() {
        if (!active) return
        val rec = PcmRecorder { frame -> sendPcm(frame) }
        if (!rec.start()) {
            fail("Microphone could not be started. Check the RECORD_AUDIO permission.")
            return
        }
        recorder = rec
        main.post { if (active) listener.onState(VoiceState.LISTENING) }
    }

    fun sendPcm(pcm: ByteArray) {
        if (!active) return
        webSocket?.send(LiveProtocol.buildAudioChunk(pcm))
    }

    fun sendClientText(text: String) {
        if (!active) return
        webSocket?.send(LiveProtocol.buildClientTextMessage(text))
    }

    fun sendToolResponses(responses: List<LiveToolResponse>) {
        val ws = webSocket ?: return
        ws.send(LiveProtocol.buildToolResponseMessage(responses))
        ws.send(LiveProtocol.buildTurnCompleteMessage())
    }

    private fun fail(message: String) {
        listener.onError(message)
        stop()
    }

    fun stop() {
        if (!active) return
        active = false
        recorder?.stop()
        recorder = null
        runCatching { webSocket?.close(1000, "bye") }
        webSocket = null
        player.stop()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
        shutdown()
    }

    private fun shutdown() {
        if (!active) {
            main.post {
                listener.onState(VoiceState.IDLE)
                listener.onClosed()
            }
            return
        }
        active = false
        recorder?.stop()
        recorder = null
        player.stop()
        runCatching { webSocket?.cancel() }
        webSocket = null
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
        main.post {
            listener.onState(VoiceState.IDLE)
            listener.onClosed()
        }
    }
}
