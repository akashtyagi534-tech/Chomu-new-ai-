package com.chomu.app

import com.chomu.app.core.ToolResult
import com.chomu.app.mcp.LocalMcpServer
import com.chomu.app.mcp.McpProtocolHandler
import com.chomu.app.mcp.McpSchemas
import com.chomu.app.mcp.McpToolProvider
import com.chomu.app.mcp.McpToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class McpTest {

    private class FakeProvider : McpToolProvider {
        private val specs: List<McpToolSpec> = listOf(
            McpSchemas.tool("ping_tool", "Echo a value", mapOf("x" to McpSchemas.prop("string", "value")), listOf("x"))
        )
        override suspend fun listTools(): List<McpToolSpec> = specs
        override suspend fun callTool(name: String, arguments: kotlinx.serialization.json.JsonObject): ToolResult {
            if (name != "ping_tool") return ToolResult(false, "unknown")
            val x = arguments["x"]?.jsonPrimitive?.content
            return if (x == null) ToolResult(false, "missing x") else ToolResult(true, "pong:$x", mapOf("x" to x))
        }
    }

    private fun parse(raw: String?) = Json.parseToJsonElement(raw!!).jsonObject

    @Test fun initializeAndListTools() = runBlocking {
        val handler = McpProtocolHandler(FakeProvider())
        val init = parse(handler.handle("""{"jsonrpc":"2.0","id":1,"method":"initialize"}"""))
        assertEquals("1", init["id"]!!.jsonPrimitive.content)
        val result = init["result"]!!.jsonObject
        assertEquals(McpProtocolHandler.PROTOCOL_VERSION, result["protocolVersion"]!!.jsonPrimitive.content)
        assertEquals("chomu-phone", result["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)

        val list = parse(handler.handle("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}"""))
        val tools = list["result"]!!.jsonObject["tools"]!!.jsonArray
        assertEquals(1, tools.size)
        assertEquals("ping_tool", tools[0].jsonObject["name"]!!.jsonPrimitive.content)

        assertNull(handler.handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
    }

    @Test fun toolCallReturnsStructuredContent() = runBlocking {
        val handler = McpProtocolHandler(FakeProvider())
        val raw = handler.handle("""{"jsonrpc":"2.0","id":"a","method":"tools/call","params":{"name":"ping_tool","arguments":{"x":"hi"}}}""")
        val resp = parse(raw)
        val result = resp["result"]!!.jsonObject
        assertTrue(!result["isError"]!!.jsonPrimitive.content.toBoolean())
        val text = result["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        val payload = parse(text)
        assertTrue(payload["ok"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("pong:hi", payload["message"]!!.jsonPrimitive.content)
        assertEquals("hi", payload["data"]!!.jsonObject["x"]!!.jsonPrimitive.content)
    }

    @Test fun errorPaths() = runBlocking {
        val handler = McpProtocolHandler(FakeProvider())
        val unknownTool = parse(handler.handle("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"nope","arguments":{}}}"""))
        assertEquals(-32602, unknownTool["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())

        val unknownMethod = parse(handler.handle("""{"jsonrpc":"2.0","id":2,"method":"nope"}"""))
        assertEquals(-32601, unknownMethod["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())

        val parseErr = parse(handler.handle("not json"))
        assertEquals(-32700, parseErr["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())

        val ping = parse(handler.handle("""{"jsonrpc":"2.0","id":3,"method":"ping"}"""))
        assertTrue(ping["result"]!!.jsonObject.isEmpty())
    }

    @Test fun constantTimeCompare() {
        assertTrue(LocalMcpServer.constantTimeEquals("Bearer abc", "Bearer abc"))
        assertTrue(!LocalMcpServer.constantTimeEquals("Bearer abc", "Bearer abd"))
        assertTrue(!LocalMcpServer.constantTimeEquals("Bearer abc", "Bearer abcd"))
    }

    @Test fun loopbackServerRequiresTokenAndServesMcp() = runBlocking {
        val handler = McpProtocolHandler(FakeProvider())
        val server = LocalMcpServer(28789, "secret-token", handler)
        val port = server.start()
        assertTrue("server did not bind", port != null && port > 0)
        try {
            val base = "http://127.0.0.1:$port"
            val health = request("$base/health", "GET", null, null)
            assertEquals(200, health.first)
            assertTrue(health.second.contains("\"ok\":true"))

            val missingAuth = request("$base/mcp", "POST", """{"jsonrpc":"2.0","id":1,"method":"ping"}""", null)
            assertEquals(401, missingAuth.first)

            val wrongAuth = request("$base/mcp", "POST", """{"jsonrpc":"2.0","id":1,"method":"ping"}""", "wrong")
            assertEquals(401, wrongAuth.first)

            val ok = request("$base/mcp", "POST", """{"jsonrpc":"2.0","id":9,"method":"ping"}""", "secret-token")
            assertEquals(200, ok.first)
            assertTrue(ok.second.contains("\"result\":{}"))

            val notFound = request("$base/other", "GET", null, null)
            assertEquals(404, notFound.first)
        } finally {
            server.stop()
        }
    }

    private fun request(url: String, method: String, body: String?, token: String?): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }
}
