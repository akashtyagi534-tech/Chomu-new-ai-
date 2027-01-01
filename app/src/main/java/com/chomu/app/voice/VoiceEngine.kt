package com.chomu.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.chomu.app.core.ChomuPrefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Wrapper around Android's system TextToSpeech engine with a suspend speak call. */
class SystemTts(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val ready = CompletableDeferred<Boolean>()
    private val speaking = AtomicBoolean(false)

    init {
        tts = TextToSpeech(appContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { speaking.set(true) }
                    override fun onDone(utteranceId: String?) { speaking.set(false) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { speaking.set(false) }
                })
            }
            if (!ready.isCompleted) ready.complete(ok)
        }
    }

    suspend fun speak(text: String, languageTag: String): Boolean {
        val ok = withTimeoutOrNull(3000) { ready.await() } ?: false
        if (!ok) return false
        val engine = tts ?: return false
        val locale = when {
            languageTag.startsWith("hi") -> Locale("hi", "IN")
            languageTag.startsWith("hinglish") -> Locale("hi", "IN")
            else -> Locale.US
        }
        runCatching {
            val availability = engine.isLanguageAvailable(locale)
            if (availability >= TextToSpeech.LANG_AVAILABLE) engine.language = locale
            engine.setSpeechRate(1.0f)
        }
        val id = "chomu-" + UUID.randomUUID()
        return suspendCancellableCoroutine { cont ->
            val listener = object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { speaking.set(true) }
                override fun onDone(utteranceId: String?) {
                    speaking.set(false)
                    if (cont.isActive) cont.resume(true)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    speaking.set(false)
                    if (cont.isActive) cont.resume(false)
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    speaking.set(false)
                    if (cont.isActive) cont.resume(false)
                }
            }
            engine.setOnUtteranceProgressListener(listener)
            val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (result != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        speaking.set(false)
    }

    fun shutdown() {
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
    }
}

/**
 * Picks the best available speaking engine: Cartesia neural TTS when a key is configured
 * (and the user did not force system TTS), otherwise Android TextToSpeech.
 */
class VoiceEngine(private val context: Context, private val prefs: ChomuPrefs) {
    private val player = PcmPlayer(CartesiaProtocol.OUTPUT_SAMPLE_RATE)
    private val cartesia = CartesiaTts(prefs)
    private val systemTts = SystemTts(context)

    suspend fun speak(text: String, language: String = prefs.state.value.language): Boolean {
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) return false
        val mode = prefs.state.value.ttsEngine
        val hasCartesia = !prefs.cartesiaKey().isNullOrBlank()
        if (mode != "system" && hasCartesia) {
            val audio = cartesia.synthesize(clean, language).getOrNull()
            if (audio != null && audio.isNotEmpty()) {
                withContext(Dispatchers.IO) { player.playAll(audio) }
                return true
            }
        }
        val lang = when (language) {
            "auto" -> com.chomu.app.core.TextTools.detectLanguage(clean)
            else -> language
        }
        return systemTts.speak(clean, lang)
    }

    suspend fun speakWithCartesia(text: String): Result<Unit> {
        val audio = cartesia.synthesize(sanitizeForSpeech(text))
        audio.onSuccess { withContext(Dispatchers.IO) { player.playAll(it) } }
        return audio.map { }
    }

    fun stop() {
        runCatching { player.stop() }
        systemTts.stop()
    }

    fun shutdown() {
        stop()
        systemTts.shutdown()
    }

    companion object {
        private val CODE_BLOCK = Regex("```[\\s\\S]*?```")
        private val MARKDOWN_LINKS = Regex("\\[([^]]+)]\\([^)]*\\)")
        private val MARKDOWN = Regex("[*_#`>~|]")

        fun sanitizeForSpeech(raw: String): String {
            var s = raw.replace(CODE_BLOCK, " ")
            s = s.replace(MARKDOWN_LINKS, "$1")
            s = s.replace(MARKDOWN, "")
            s = s.replace(Regex("\\s+"), " ").trim()
            return if (s.length > 600) s.take(597) + "..." else s
        }
    }
}
