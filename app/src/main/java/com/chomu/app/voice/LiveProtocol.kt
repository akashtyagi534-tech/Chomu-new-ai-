package com.chomu.app.voice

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

data class LiveToolCall(val id: String, val name: String, val argsJson: String)

data class LiveToolResponse(val id: String, val name: String, val resultJson: String)

sealed class LiveEvent {
    object SetupComplete : LiveEvent()
    data class Audio(val pcmBase64: String) : LiveEvent()
    data class InputTranscript(val text: String) : LiveEvent()
    data class OutputTranscript(val text: String) : LiveEvent()
    object TurnComplete : LiveEvent()
    object Interrupted : LiveEvent()
    data class ToolCalls(val calls: List<LiveToolCall>) : LiveEvent()
    data class GoAway(val timeLeft: String) : LiveEvent()
    data class ServerError(val message: String) : LiveEvent()
    object Unknown : LiveEvent()
}

/** Pure JSON protocol helpers for the Gemini Live BidiGenerateContent WebSocket. */
object LiveProtocol {
    const val WS_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    const val AUDIO_MIME = "audio/pcm;rate=16000"
    const val INPUT_SAMPLE_RATE = 16000
    const val OUTPUT_SAMPLE_RATE = 24000

    fun url(apiKey: String): String = "$WS_URL?key=$apiKey"

    fun buildSetup(
        model: String,
        systemPrompt: String,
        voiceName: String,
        toolsEnabled: Boolean,
        language: String = "auto"
    ): String {
        val modelName = if (model.startsWith("models/")) model else "models/$model"
        val root = buildJsonObject {
            put("setup", buildJsonObject {
                put("model", modelName)
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                    put("speechConfig", buildJsonObject {
                        put("voiceConfig", buildJsonObject {
                            put("prebuiltVoiceConfig", buildJsonObject { put("voiceName", voiceName) })
                        })
                        if (language == "hi" || language == "hinglish") {
                            put("languageCode", "hi-IN")
                        }
                    })
                })
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
                })
                put("inputAudioTranscription", buildJsonObject { })
                put("outputAudioTranscription", buildJsonObject { })
                if (toolsEnabled) {
                    put("tools", buildJsonArray { add(buildJsonObject { put("functionDeclarations", toolDeclarations()) }) })
                }
            })
        }
        return root.toString()
    }

    fun toolDeclarations(): JsonArray = buildJsonArray {
        add(fn("get_ui_tree", "Read the current screen as a numbered list of visible controls.", emptyMap()))
        add(fn("tap_text", "Tap a visible control by its label.", mapOf("target" to prop("string", "Label of the control to tap"))))
        add(fn("tap_number", "Tap an item shown by show_numbers.", mapOf("number" to prop("integer", "1-based number"))))
        add(fn("show_numbers", "Number the tappable items on screen when a match is ambiguous.", emptyMap()))
        add(fn("type_text", "Type text into the focused or first visible field.", mapOf(
            "text" to prop("string", "Text to type"),
            "submit" to prop("boolean", "Submit after typing (only if user asked)")
        )))
        add(fn("global_action", "System navigation action.", mapOf("action" to prop("string", "back|home|recents|notifications|quick_settings|lock_screen"))))
        add(fn("scroll", "Scroll the screen.", mapOf("direction" to prop("string", "up|down"))))
        add(fn("open_app", "Open an installed app by name or package.", mapOf("app" to prop("string", "App name or package"))))
        add(fn("flash_toggle", "Turn the torch on or off.", mapOf("enable" to prop("boolean", "true=on, false=off, omit=toggle"))))
        add(fn("speak", "Show a short message and speak it aloud.", mapOf("text" to prop("string", "Text to say"))))
        add(fn("save_memory", "Save a durable fact about the user.", mapOf("key" to prop("string", "Short label"), "value" to prop("string", "Fact value"))))
        add(fn("search_memory", "Search saved facts about the user.", mapOf("query" to prop("string", "Search text"))))
        add(fn("list_skills", "List installed skills.", emptyMap()))
    }

    private fun prop(type: String, description: String): JsonObject = buildJsonObject {
        put("type", type.uppercase())
        put("description", description)
    }

    private fun fn(name: String, description: String, properties: Map<String, JsonObject>): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("parameters", buildJsonObject {
            put("type", "OBJECT")
            put("properties", buildJsonObject {
                for ((k, v) in properties) put(k, v)
            })
        })
    }

    fun buildAudioChunk(pcm: ByteArray, sampleRate: Int = INPUT_SAMPLE_RATE): String {
        val b64 = java.util.Base64.getEncoder().encodeToString(pcm)
        return buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("mediaChunks", buildJsonArray {
                    add(buildJsonObject {
                        put("mimeType", "audio/pcm;rate=$sampleRate")
                        put("data", b64)
                    })
                })
            })
        }.toString()
    }

    fun buildToolResponseMessage(responses: List<LiveToolResponse>): String = buildJsonObject {
        put("toolResponse", buildJsonObject {
            put("functionResponses", buildJsonArray {
                for (r in responses) {
                    add(buildJsonObject {
                        put("id", r.id)
                        put("name", r.name)
                        val parsed = runCatching { Json.parseToJsonElement(r.resultJson) }.getOrNull()
                        put("response", parsed?.let { el ->
                            if (el is JsonObject) el else buildJsonObject { put("result", el) }
                        } ?: buildJsonObject { put("result", r.resultJson) })
                    })
                }
            })
        })
    }.toString()

    fun buildClientTextMessage(text: String): String =
        buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", text) }) })
                    })
                })
                put("turnComplete", true)
            })
        }.toString()

    fun buildTurnCompleteMessage(): String =
        buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray { })
                put("turnComplete", true)
            })
        }.toString()

    fun parseMessage(raw: String): LiveEvent {
        val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return LiveEvent.Unknown
        if (root.containsKey("setupComplete")) return LiveEvent.SetupComplete
        if (root.containsKey("goAway")) {
            val t = runCatching { root["goAway"]!!.jsonObject["timeLeft"]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
            return LiveEvent.GoAway(t)
        }
        if (root.containsKey("error")) {
            val msg = runCatching {
                root["error"]!!.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: "Live session error"
            return LiveEvent.ServerError(msg)
        }
        if (root.containsKey("toolCall")) {
            val calls = runCatching {
                root["toolCall"]!!.jsonObject["functionCalls"]?.jsonArray.orEmpty().map { el ->
                    val o = el.jsonObject
                    LiveToolCall(
                        id = o["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        argsJson = o["args"]?.toString() ?: "{}"
                    )
                }
            }.getOrNull().orEmpty()
            if (calls.isNotEmpty()) return LiveEvent.ToolCalls(calls)
        }
        val sc = root["serverContent"]?.jsonObject ?: return LiveEvent.Unknown
        if (sc["interrupted"]?.jsonPrimitive?.contentOrNull == "true") return LiveEvent.Interrupted
        sc["inputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let {
            if (it.isNotEmpty()) return LiveEvent.InputTranscript(it)
        }
        sc["outputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let {
            if (it.isNotEmpty()) return LiveEvent.OutputTranscript(it)
        }
        sc["modelTurn"]?.jsonObject?.get("parts")?.jsonArray?.forEach { part ->
            val inline = runCatching { part.jsonObject["inlineData"]?.jsonObject }.getOrNull()
            val data = inline?.get("data")?.jsonPrimitive?.contentOrNull
            if (!data.isNullOrEmpty()) return LiveEvent.Audio(data)
        }
        if (sc["turnComplete"]?.jsonPrimitive?.contentOrNull == "true") return LiveEvent.TurnComplete
        return LiveEvent.Unknown
    }
}
