package com.chomu.app.mcp

import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Dependency-free loopback-only Streamable HTTP MCP bridge. Binds 127.0.0.1 only, requires
 * a bearer token on /mcp, supports port fallback and exposes /health without auth.
 */
class LocalMcpServer(
    private val requestedPort: Int,
    private val token: String,
    private val handler: McpProtocolHandler,
    private val onLog: (String) -> Unit = {}
) {
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val running = AtomicBoolean(false)
    private val requestCounter = AtomicInteger(0)

    @Volatile
    var boundPort: Int = -1
        private set

    fun start(): Int? {
        if (running.get()) return boundPort
        val loopback = InetAddress.getByName("127.0.0.1")
        for (offset in 0..10) {
            val candidate = requestedPort + offset
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(java.net.InetSocketAddress(loopback, candidate), 16)
                serverSocket = socket
                boundPort = candidate
                break
            } catch (_: Exception) {
                // try next port
            }
        }
        val socket = serverSocket ?: return null
        running.set(true)
        acceptThread = Thread({
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    continue
                }
                Thread({ handleClient(client) }, "chomu-mcp-${requestCounter.incrementAndGet()}").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "chomu-mcp-accept").apply { isDaemon = true; start() }
        onLog("MCP bridge listening on 127.0.0.1:$boundPort")
        return boundPort
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        boundPort = -1
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            if (!socket.inetAddress.isLoopbackAddress) return
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            runCatching { serveOne(input, output) }
        }
    }

    private fun serveOne(input: InputStream, output: OutputStream) {
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            if (headers.size > 100) break
        }
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength > MAX_BODY_BYTES) {
            writeResponse(output, 413, "{\"error\":\"payload too large\"}", close = true)
            return
        }
        val body = if (contentLength > 0) readBody(input, contentLength) else ByteArray(0)

        if (method == "GET" && path == "/health") {
            writeResponse(output, 200, "{\"ok\":true,\"port\":$boundPort,\"server\":\"${McpProtocolHandler.SERVER_NAME}\"}", close = true)
            return
        }
        if (path != "/mcp") {
            writeResponse(output, 404, "{\"error\":\"not found\"}", close = true)
            return
        }
        if (method != "POST") {
            writeResponse(output, 405, "{\"error\":\"method not allowed\"}", close = true, extraHeaders = mapOf("Allow" to "POST"))
            return
        }
        val auth = headers["authorization"].orEmpty()
        val expected = "Bearer $token"
        if (token.isBlank() || !constantTimeEquals(auth, expected)) {
            writeResponse(output, 401, "{\"error\":\"unauthorized\"}", close = true, extraHeaders = mapOf("WWW-Authenticate" to "Bearer"))
            return
        }
        if (body.isEmpty()) {
            writeResponse(output, 400, "{\"error\":\"empty body\"}", close = true)
            return
        }
        val response = runBlocking { handler.handle(String(body, StandardCharsets.UTF_8)) }
        if (response == null) {
            writeResponse(output, 202, "", close = true)
        } else {
            writeResponse(output, 200, response, close = true)
        }
    }

    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(StandardCharsets.UTF_8.name())
            if (b == '\n'.code) {
                val s = buf.toString(StandardCharsets.UTF_8.name())
                return s.removeSuffix("\r")
            }
            if (buf.size() > MAX_HEADER_BYTES) return null
            buf.write(b)
            prev = b
        }
    }

    private fun readBody(input: InputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(out, off, length - off)
            if (n < 0) break
            off += n
        }
        return if (off == length) out else out.copyOf(off)
    }

    private fun writeResponse(
        output: OutputStream,
        status: Int,
        body: String,
        close: Boolean,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val payload = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"; 202 -> "Accepted"; 400 -> "Bad Request"; 401 -> "Unauthorized"
            404 -> "Not Found"; 405 -> "Method Not Allowed"; 413 -> "Payload Too Large"
            else -> "Error"
        }
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
        sb.append("Content-Type: application/json; charset=utf-8\r\n")
        sb.append("Content-Length: ").append(payload.size).append("\r\n")
        sb.append("Cache-Control: no-store\r\n")
        for ((k, v) in extraHeaders) sb.append(k).append(": ").append(v).append("\r\n")
        if (close) sb.append("Connection: close\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        if (payload.isNotEmpty()) output.write(payload)
        output.flush()
    }

    companion object {
        const val MAX_BODY_BYTES = 8 * 1024 * 1024
        const val MAX_HEADER_BYTES = 16 * 1024

        fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
            return diff == 0
        }
    }
}
