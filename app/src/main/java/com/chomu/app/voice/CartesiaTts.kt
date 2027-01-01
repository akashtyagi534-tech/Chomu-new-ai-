package com.chomu.app.voice

import com.chomu.app.core.ChomuPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object CartesiaProtocol {
    const val TTS_URL = "https://api.cartesia.ai/tts/bytes"
    const val OUTPUT_SAMPLE_RATE = 24_000

    fun buildBody(text: String, voiceId: String, model: String, language: String?): String =
        buildJsonObject {
            put("model_id", model)
            put("transcript", text)
            put("voice", buildJsonObject {
                put("mode", "id")
                put("id", voiceId)
            })
            if (!language.isNullOrBlank() && language != "auto" && language != "hinglish") {
                put("language", language)
            }
            put("output_format", buildJsonObject {
                put("container", "raw")
                put("encoding", "pcm_s16le")
                put("sample_rate", OUTPUT_SAMPLE_RATE)
            })
            put("add_timestamps", false)
        }.toString()
}

class CartesiaTts(private val prefs: ChomuPrefs, private val http: OkHttpClient? = null) {

    private val client: OkHttpClient by lazy {
        http ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun synthesize(text: String, language: String = "auto"): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val key = prefs.cartesiaKey()
            if (key.isNullOrBlank()) return@withContext Result.failure(IllegalStateException("Cartesia API key is not set"))
            val settings = prefs.state.value
            val lang = when (language) {
                "hi", "hinglish" -> "hi"
                "en" -> "en"
                else -> null
            }
            val body = CartesiaProtocol.buildBody(text, settings.cartesiaVoiceId, settings.cartesiaModel, lang)
            runCatching {
                val request = Request.Builder()
                    .url(CartesiaProtocol.TTS_URL)
                    .header("X-API-Key", key)
                    .header("Cartesia-Version", settings.cartesiaVersion)
                    .header("Content-Type", "application/json")
                    .post(body.toRequestBody(jsonMedia))
                    .build()
                client.newCall(request).execute().use { resp ->
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    if (!resp.isSuccessful) {
                        val msg = runCatching {
                            val o = Json.parseToJsonElement(String(bytes)).jsonObject
                            (o["message"] ?: o["error"] ?: o["title"])?.jsonPrimitive?.contentOrNull
                        }.getOrNull() ?: "HTTP ${resp.code}"
                        error("Cartesia error: ${msg.take(200)}")
                    }
                    if (bytes.isEmpty()) error("Cartesia returned empty audio")
                    bytes
                }
            }
        }
}
