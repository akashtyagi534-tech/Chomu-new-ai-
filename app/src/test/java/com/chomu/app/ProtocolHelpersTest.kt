package com.chomu.app

import com.chomu.app.brain.GeminiProtocol
import com.chomu.app.core.AppUpdateChecker
import com.chomu.app.core.ChatMessage
import com.chomu.app.voice.LiveEvent
import com.chomu.app.voice.LiveProtocol
import com.chomu.app.voice.LiveToolResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProtocolHelpersTest {

    private fun obj(raw: String) = Json.parseToJsonElement(raw).jsonObject

    // ---------- LiveProtocol ----------

    @Test fun liveUrlIncludesKey() {
        assertEquals("${LiveProtocol.WS_URL}?key=abc", LiveProtocol.url("abc"))
    }

    @Test fun liveSetupContainsModelVoiceAndTools() {
        val setup = obj(LiveProtocol.buildSetup(
            model = "gemini-2.0-flash-live-001",
            systemPrompt = "Be brief",
            voiceName = "Kore",
            toolsEnabled = true
        )).getValue("setup").jsonObject
        assertEquals("models/gemini-2.0-flash-live-001", setup["model"]!!.jsonPrimitive.content)
        val gen = setup["generationConfig"]!!.jsonObject
        assertEquals("AUDIO", gen["responseModalities"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals(
            "Kore",
            gen["speechConfig"]!!.jsonObject["voiceConfig"]!!.jsonObject["prebuiltVoiceConfig"]!!.jsonObject["voiceName"]!!.jsonPrimitive.content
        )
        assertEquals(
            "Be brief",
            setup["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        )
        val decls = setup["tools"]!!.jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray
        assertEquals(13, decls.size)
    }

    @Test fun liveSetupOmitsToolsWhenDisabledAndAddsHindiLanguage() {
        val setup = obj(LiveProtocol.buildSetup("models/x", "p", "Puck", toolsEnabled = false, language = "hinglish"))
            .getValue("setup").jsonObject
        assertFalse(setup.containsKey("tools"))
        assertEquals("hi-IN", setup["generationConfig"]!!.jsonObject["speechConfig"]!!.jsonObject["languageCode"]!!.jsonPrimitive.content)
    }

    @Test fun liveAudioChunkEncodesBase64() {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val chunk = obj(LiveProtocol.buildAudioChunk(pcm)).getValue("realtimeInput").jsonObject
            .getValue("mediaChunks").jsonArray[0].jsonObject
        assertEquals("audio/pcm;rate=16000", chunk["mimeType"]!!.jsonPrimitive.content)
        assertTrue(pcm.contentEquals(Base64.getDecoder().decode(chunk["data"]!!.jsonPrimitive.content)))
    }

    @Test fun liveToolResponseAndClientText() {
        val resp = obj(LiveProtocol.buildToolResponseMessage(listOf(
            LiveToolResponse("id1", "tap_text", """{"ok":true,"message":"done"}""")
        )))
        val fn = resp["toolResponse"]!!.jsonObject["functionResponses"]!!.jsonArray[0].jsonObject
        assertEquals("id1", fn["id"]!!.jsonPrimitive.content)
        assertEquals("tap_text", fn["name"]!!.jsonPrimitive.content)
        assertTrue(fn["response"]!!.jsonObject["ok"]!!.jsonPrimitive.booleanOrNull == true)

        val text = obj(LiveProtocol.buildClientTextMessage("User confirmed"))
        val cc = text["clientContent"]!!.jsonObject
        assertTrue(cc["turnComplete"]!!.jsonPrimitive.booleanOrNull == true)
        assertEquals("User confirmed", cc["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test fun liveParseEvents() {
        assertEquals(LiveEvent.SetupComplete, LiveProtocol.parseMessage("""{"setupComplete":{}}"""))
        assertEquals(LiveEvent.TurnComplete, LiveProtocol.parseMessage("""{"serverContent":{"turnComplete":true}}"""))
        assertEquals(LiveEvent.Interrupted, LiveProtocol.parseMessage("""{"serverContent":{"interrupted":true}}"""))
        assertEquals(LiveEvent.Audio("QUJD"), LiveProtocol.parseMessage("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"data":"QUJD","mimeType":"audio/pcm"}}]}}}"""))
        assertEquals(LiveEvent.InputTranscript("hi"), LiveProtocol.parseMessage("""{"serverContent":{"inputTranscription":{"text":"hi"}}}"""))
        assertEquals(LiveEvent.OutputTranscript("yo"), LiveProtocol.parseMessage("""{"serverContent":{"outputTranscription":{"text":"yo"}}}"""))
        assertEquals(LiveEvent.GoAway("10s"), LiveProtocol.parseMessage("""{"goAway":{"timeLeft":"10s"}}"""))
        assertEquals(LiveEvent.ServerError("bad"), LiveProtocol.parseMessage("""{"error":{"message":"bad"}}"""))
        assertEquals(LiveEvent.Unknown, LiveProtocol.parseMessage("not json"))
        assertEquals(LiveEvent.Unknown, LiveProtocol.parseMessage("""{"serverContent":{}}"""))
    }

    @Test fun liveParseToolCalls() {
        val event = LiveProtocol.parseMessage("""{"toolCall":{"functionCalls":[{"id":"c1","name":"tap_text","args":{"target":"Search"}}]}}""")
        assertTrue(event is LiveEvent.ToolCalls)
        val call = (event as LiveEvent.ToolCalls).calls.single()
        assertEquals("c1", call.id)
        assertEquals("tap_text", call.name)
        assertTrue(call.argsJson.contains("Search"))
    }

    // ---------- Gemini REST protocol ----------

    @Test fun geminiRequestSkipsSystemAndMapsAssistantRole() {
        val history = listOf(
            ChatMessage(role = "user", text = "hello"),
            ChatMessage(role = "assistant", text = "hi"),
            ChatMessage(role = "system", text = "ignored"),
            ChatMessage(role = "user", text = "how are you")
        )
        val root = obj(GeminiProtocol.buildRequestBody(history, "System prompt"))
        assertEquals("System prompt", root["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
        val contents = root["contents"]!!.jsonArray
        assertEquals(3, contents.size)
        assertEquals("user", contents[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("model", contents[1].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", contents[2].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(1024, root["generationConfig"]!!.jsonObject["maxOutputTokens"]!!.jsonPrimitive.int)
    }

    @Test fun geminiResponseParsing() {
        val ok = """{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"there"}]}}]}"""
        assertEquals("Hello there", GeminiProtocol.parseResponse(ok).getOrThrow())
        val err = """{"error":{"message":"API key invalid"}}"""
        val failed = GeminiProtocol.parseResponse(err)
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()!!.message!!.contains("API key invalid"))
        assertTrue(GeminiProtocol.parseResponse("{}").isFailure)
        assertTrue(GeminiProtocol.parseResponse("{}").exceptionOrNull()!!.message!!.contains("no candidates"))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=K",
            GeminiProtocol.buildUrl("gemini-2.5-flash", "K")
        )
    }

    // ---------- Update checker ----------

    @Test fun updateCheckerParsesNewerRelease() {
        val json = """
            {"tag_name":"v1.1.0","name":"CHOMU 1.1","body":"Notes","html_url":"https://example.com/r",
             "assets":[{"name":"CHOMU-v1.1.0.apk","browser_download_url":"https://example.com/app.apk"}]}
        """.trimIndent()
        val info = AppUpdateChecker.parseRelease(json, "1.0.0")
        assertNotNull(info)
        assertEquals("v1.1.0", info!!.versionTag)
        assertEquals("CHOMU 1.1", info.title)
        assertEquals("https://example.com/app.apk", info.apkUrl)
        assertNull(AppUpdateChecker.parseRelease(json, "1.1.0"))
        assertNull(AppUpdateChecker.parseRelease("not json", "1.0.0"))
    }

    @Test fun updateCheckerHandlesMissingAssets() {
        val json = """{"tag_name":"v2.0.0","body":"big"}"""
        val info = AppUpdateChecker.parseRelease(json, "1.0.0")!!
        assertNull(info.apkUrl)
        assertEquals("CHOMU v2.0.0", info.title)
        assertEquals("https://github.com/akashtyagi534-tech/Chomu-new-ai-/releases/latest", info.releasePageUrl)
    }
}
