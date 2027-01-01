package com.chomu.app.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom

/** App-private settings. API keys are encrypted with [SecureStore], never stored in plain text. */
class ChomuPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
    private val secure = SecureStore()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state

    init {
        if (prefs.getString(KEY_MCP_TOKEN, null).isNullOrBlank()) {
            prefs.edit().putString(KEY_MCP_TOKEN, newToken()).apply()
        }
        refresh()
    }

    fun refresh() {
        _state.value = load()
    }

    private fun load(): AppSettings {
        val g = geminiKey().orEmpty()
        val c = cartesiaKey().orEmpty()
        return AppSettings(
            userName = prefs.getString(KEY_USER_NAME, "") ?: "",
            language = prefs.getString(KEY_LANGUAGE, "auto") ?: "auto",
            hasGeminiKey = g.isNotBlank(),
            geminiKeyHint = if (g.isNotBlank()) TextTools.maskSecret(g) else "",
            hasCartesiaKey = c.isNotBlank(),
            cartesiaKeyHint = if (c.isNotBlank()) TextTools.maskSecret(c) else "",
            geminiTextModel = prefs.getString(KEY_GEMINI_TEXT_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash",
            geminiLiveModel = prefs.getString(KEY_GEMINI_LIVE_MODEL, "gemini-2.0-flash-live-001") ?: "gemini-2.0-flash-live-001",
            geminiVoice = prefs.getString(KEY_GEMINI_VOICE, "Kore") ?: "Kore",
            cartesiaModel = prefs.getString(KEY_CARTESIA_MODEL, "sonic-2") ?: "sonic-2",
            cartesiaVoiceId = prefs.getString(KEY_CARTESIA_VOICE, DEFAULT_CARTESIA_VOICE) ?: DEFAULT_CARTESIA_VOICE,
            cartesiaVersion = prefs.getString(KEY_CARTESIA_VERSION, "2025-04-16") ?: "2025-04-16",
            ttsEngine = prefs.getString(KEY_TTS_ENGINE, "auto") ?: "auto",
            speakReplies = prefs.getBoolean(KEY_SPEAK_REPLIES, true),
            customInstructions = prefs.getString(KEY_CUSTOM_INSTRUCTIONS, "") ?: "",
            skillsRegistryUrl = prefs.getString(KEY_REGISTRY_URL, AppSettings.DEFAULT_REGISTRY_URL)
                ?: AppSettings.DEFAULT_REGISTRY_URL,
            mcpToken = prefs.getString(KEY_MCP_TOKEN, "") ?: "",
            mcpPort = prefs.getInt(KEY_MCP_PORT, 8789),
            liveToolsEnabled = prefs.getBoolean(KEY_LIVE_TOOLS, true),
            overlayHint = prefs.getBoolean(KEY_OVERLAY_HINT, true)
        )
    }

    private fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        refresh()
    }

    fun setUserName(v: String) = putString(KEY_USER_NAME, v.trim())
    fun setLanguage(v: String) = putString(KEY_LANGUAGE, v)
    fun setGeminiTextModel(v: String) = putString(KEY_GEMINI_TEXT_MODEL, v.trim().ifEmpty { "gemini-2.5-flash" })
    fun setGeminiLiveModel(v: String) = putString(KEY_GEMINI_LIVE_MODEL, v.trim().ifEmpty { "gemini-2.0-flash-live-001" })
    fun setGeminiVoice(v: String) = putString(KEY_GEMINI_VOICE, v.trim().ifEmpty { "Kore" })
    fun setCartesiaModel(v: String) = putString(KEY_CARTESIA_MODEL, v.trim().ifEmpty { "sonic-2" })
    fun setCartesiaVoice(v: String) = putString(KEY_CARTESIA_VOICE, v.trim().ifEmpty { DEFAULT_CARTESIA_VOICE })
    fun setCartesiaVersion(v: String) = putString(KEY_CARTESIA_VERSION, v.trim().ifEmpty { "2025-04-16" })
    fun setTtsEngine(v: String) = putString(KEY_TTS_ENGINE, v)
    fun setSpeakReplies(v: Boolean) {
        prefs.edit().putBoolean(KEY_SPEAK_REPLIES, v).apply(); refresh()
    }
    fun setCustomInstructions(v: String) = putString(KEY_CUSTOM_INSTRUCTIONS, v.trim())
    fun setSkillsRegistryUrl(v: String) = putString(KEY_REGISTRY_URL, v.trim().ifEmpty { AppSettings.DEFAULT_REGISTRY_URL })
    fun setMcpPort(v: Int) {
        prefs.edit().putInt(KEY_MCP_PORT, v.coerceIn(8789, 8799)).apply(); refresh()
    }
    fun setLiveToolsEnabled(v: Boolean) {
        prefs.edit().putBoolean(KEY_LIVE_TOOLS, v).apply(); refresh()
    }
    fun setOverlayHint(v: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY_HINT, v).apply(); refresh()
    }

    fun geminiKey(): String? = secure.decrypt(securePrefs.getString(KEY_SECURE_GEMINI, null))
    fun cartesiaKey(): String? = secure.decrypt(securePrefs.getString(KEY_SECURE_CARTESIA, null))

    fun setGeminiKey(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) securePrefs.edit().remove(KEY_SECURE_GEMINI).apply()
        else secure.encrypt(value)?.let { securePrefs.edit().putString(KEY_SECURE_GEMINI, it).apply() }
        refresh()
    }

    fun setCartesiaKey(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) securePrefs.edit().remove(KEY_SECURE_CARTESIA).apply()
        else secure.encrypt(value)?.let { securePrefs.edit().putString(KEY_SECURE_CARTESIA, it).apply() }
        refresh()
    }

    fun rotateMcpToken(): String {
        val token = newToken()
        prefs.edit().putString(KEY_MCP_TOKEN, token).apply()
        refresh()
        return token
    }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PREFS_NAME = "chomu_prefs"
        const val SECURE_PREFS_NAME = "chomu_secure_keys"
        const val DEFAULT_CARTESIA_VOICE = "a0e99841-438c-4a64-b695-e035902adad6"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_SECURE_GEMINI = "gemini_api_key"
        private const val KEY_SECURE_CARTESIA = "cartesia_api_key"
        private const val KEY_GEMINI_TEXT_MODEL = "gemini_text_model"
        private const val KEY_GEMINI_LIVE_MODEL = "gemini_live_model"
        private const val KEY_GEMINI_VOICE = "gemini_voice"
        private const val KEY_CARTESIA_MODEL = "cartesia_model"
        private const val KEY_CARTESIA_VOICE = "cartesia_voice_id"
        private const val KEY_CARTESIA_VERSION = "cartesia_version"
        private const val KEY_TTS_ENGINE = "tts_engine"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_CUSTOM_INSTRUCTIONS = "custom_instructions"
        private const val KEY_REGISTRY_URL = "skills_registry_url"
        private const val KEY_MCP_TOKEN = "mcp_token"
        private const val KEY_MCP_PORT = "mcp_port"
        private const val KEY_LIVE_TOOLS = "live_tools_enabled"
        private const val KEY_OVERLAY_HINT = "overlay_hint"
    }
}
