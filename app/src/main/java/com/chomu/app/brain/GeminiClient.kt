package com.chomu.app.brain

import com.chomu.app.core.ChatMessage
import com.chomu.app.core.ChomuPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Pure request/response helpers for the Gemini generateContent REST API. */
object GeminiProtocol {
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    fun buildRequestBody(
        history: List<ChatMessage>,
        systemPrompt: String,
        maxOutputTokens: Int = 1024,
        temperature: Double = 0.7
    ): String {
        val root = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
            })
            put("contents", buildJsonArray {
                for (m in history.takeLast(20)) {
                    val role = when (m.role.lowercase()) {
                        "assistant", "model" -> "model"
                        "user" -> "user"
                        else -> continue
                    }
                    add(buildJsonObject {
                        put("role", role)
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", m.text.take(8000)) })
                        })
                    })
                }
            })
            put("generationConfig", buildJsonObject {
                put("temperature", temperature)
                put("maxOutputTokens", maxOutputTokens)
                put("topP", 0.95)
            })
        }
        return root.toString()
    }

    fun parseResponse(raw: String): Result<String> {
        return runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            root["error"]?.let { err ->
                val obj = runCatching { err.jsonObject }.getOrNull()
                val message = obj?.get("message")?.jsonPrimitive?.contentOrNull ?: err.toString()
                error("Gemini error: $message")
            }
            val candidates = root["candidates"]?.jsonArray ?: error("Gemini returned no candidates")
            val parts = candidates.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?: error("Gemini returned an empty response")
            val text = parts.mapNotNull { part ->
                runCatching { part.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            }.joinToString("").trim()
            if (text.isEmpty()) error("Gemini returned an empty response")
            text
        }
    }

    fun buildUrl(model: String, apiKey: String): String =
        "$BASE_URL/${model.trim()}:generateContent?key=$apiKey"
}

class GeminiClient(private val prefs: ChomuPrefs, private val http: OkHttpClient? = null) {

    private val client: OkHttpClient by lazy {
        http ?: OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun generate(history: List<ChatMessage>, systemPrompt: String): Result<String> =
        withContext(Dispatchers.IO) {
            val key = prefs.geminiKey()
            if (key.isNullOrBlank()) return@withContext Result.failure(IllegalStateException("Gemini API key is not set"))
            val model = prefs.state.value.geminiTextModel
            val body = GeminiProtocol.buildRequestBody(history, systemPrompt)
            runCatching {
                val request = Request.Builder()
                    .url(GeminiProtocol.buildUrl(model, key))
                    .header("Content-Type", "application/json")
                    .post(body.toRequestBody(jsonMedia))
                    .build()
                client.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val message = runCatching {
                            val m = Json.parseToJsonElement(text).jsonObject
                            m["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                        }.getOrNull() ?: "HTTP ${resp.code}"
                        error("Gemini error: ${message.take(240)}")
                    }
                    GeminiProtocol.parseResponse(text).getOrThrow()
                }
            }
        }
}
