package com.phlox.tvwebbrowser.remote

import android.util.Log
import com.phlox.tvwebbrowser.send.HttpException
import com.phlox.tvwebbrowser.send.HttpRequest
import com.phlox.tvwebbrowser.send.HttpRequestReader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.Collections

/**
 * Always-on LAN HTTP + WebSocket server for phone remote control.
 * - `GET /`, `GET /remote.js`, `GET /remote.css`: serves the H5 trackpad & remote UI from assets.
 * - `GET /ping`: returns server status JSON.
 * - `GET /ws?k=<token>`: upgrades to RFC 6455 WebSocket for low-latency pointer, scroll, URL, and text input.
 */
class RemoteControlServer(
    @Volatile var token: String,
    private val host: Host,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val bindAddress: InetAddress? = null
) {
    interface Host {
        fun asset(path: String): Asset?
        fun currentState(): RemoteState
        fun onCommand(command: RemoteCommand, reply: (String) -> Unit)
    }

    class Asset(val bytes: ByteArray, val contentType: String)

    companion object {
        private const val TAG = "RemoteControlServer"
        private const val HTTP_READ_TIMEOUT = 15_000
        private const val WS_READ_TIMEOUT = 0
        private const val MAX_WS_CLIENTS = 6
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wsClients = Collections.synchronizedSet(HashSet<WebSocketConnection>())
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var port: Int = 0
        private set

    private val _clientCount = MutableStateFlow(0)
    val clientCount: StateFlow<Int> = _clientCount

    fun start(preferredPort: Int): Int {
        if (serverSocket != null) return port
        val socket = bind(preferredPort) ?: return 0
        serverSocket = socket
        port = socket.localPort
        acceptJob = scope.launch {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                launch { handle(client) }
            }
        }
        return port
    }

    fun rotateToken(newToken: String) {
        token = newToken
        disconnectAllClients()
    }

    fun disconnectAllClients() {
        val snapshot = synchronized(wsClients) { wsClients.toList() }
        snapshot.forEach { it.sendClose(4001, "Token rotated") }
        synchronized(wsClients) { wsClients.clear() }
        _clientCount.value = 0
    }

    fun broadcastState(state: RemoteState) {
        val json = RemoteProtocol.encodeState(state)
        val snapshot = synchronized(wsClients) { wsClients.toList() }
        if (snapshot.isEmpty()) return
        scope.launch {
            snapshot.forEach { conn ->
                if (!conn.sendText(json)) {
                    val count = synchronized(wsClients) {
                        wsClients.remove(conn)
                        wsClients.size
                    }
                    _clientCount.value = count
                }
            }
        }
    }

    fun stop() {
        port = 0
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        disconnectAllClients()
        scope.cancel()
    }

    private fun bind(preferred: Int): ServerSocket? {
        for (candidate in listOf(preferred, 0).distinct()) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(bindAddress, candidate))
                }
            } catch (e: IOException) {
                Log.w(TAG, "cannot bind port $candidate", e)
            }
        }
        return null
    }

    private suspend fun handle(socket: Socket) {
        var upgraded = false
        try {
            socket.soTimeout = HTTP_READ_TIMEOUT
            socket.tcpNoDelay = true
            val input = socket.getInputStream().buffered()
            val output = socket.getOutputStream()
            val request = try {
                HttpRequestReader.read(input) ?: return
            } catch (e: HttpException) {
                respondJson(output, e.status, JSONObject().put("error", "bad_request"))
                return
            }

            when {
                request.path == "/ping" -> {
                    respondJson(
                        output, 200,
                        JSONObject()
                            .put("app", "desktvbrowser")
                            .put("clients", _clientCount.value)
                    )
                }
                request.path == "/ws" -> {
                    if (handleWebSocketUpgrade(socket, request, input, output)) {
                        upgraded = true
                    }
                }
                request.method == "GET" -> {
                    val assetPath = if (request.path == "/") "/index.html" else request.path
                    val asset = host.asset(assetPath)
                    if (asset == null) {
                        respondJson(output, 404, JSONObject().put("error", "not_found"))
                    } else {
                        respondBytes(output, 200, asset.contentType, asset.bytes)
                    }
                }
                else -> respondJson(output, 404, JSONObject().put("error", "not_found"))
            }
        } catch (_: SocketException) {
        } catch (e: IOException) {
            Log.d(TAG, "connection error: $e")
        } catch (e: Exception) {
            Log.e(TAG, "unexpected connection error", e)
        } finally {
            if (!upgraded) {
                try {
                    socket.close()
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun handleWebSocketUpgrade(
        socket: Socket,
        request: HttpRequest,
        input: java.io.InputStream,
        output: OutputStream
    ): Boolean {
        val upgrade = request.header("upgrade")
        val wsKey = request.header("sec-websocket-key")
        if (!"websocket".equals(upgrade, ignoreCase = true) || wsKey.isNullOrBlank()) {
            respondJson(output, 400, JSONObject().put("error", "bad_websocket_request"))
            return false
        }
        val givenToken = request.query["k"].orEmpty()
        if (!hasValidToken(givenToken)) {
            respondJson(output, 403, JSONObject().put("error", "invalid_token"))
            return false
        }
        synchronized(wsClients) {
            if (wsClients.size >= MAX_WS_CLIENTS) {
                respondJson(output, 503, JSONObject().put("error", "too_many_clients"))
                return false
            }
        }

        socket.soTimeout = WS_READ_TIMEOUT
        WebSocketConnection.writeHandshakeResponse(output, wsKey)
        val conn = WebSocketConnection(socket, input, output)
        _clientCount.value = synchronized(wsClients) {
            wsClients.add(conn)
            wsClients.size
        }

        // Send initial TV state right after connecting
        scope.launch {
            val state = try {
                kotlinx.coroutines.withContext(mainDispatcher) { host.currentState() }
            } catch (_: Exception) {
                RemoteState()
            }
            conn.sendText(RemoteProtocol.encodeState(state))
        }

        try {
            conn.readLoop { message ->
                val command = RemoteProtocol.parse(message) ?: return@readLoop
                if (command is RemoteCommand.Ping) {
                    conn.sendText(RemoteProtocol.encodePong())
                    return@readLoop
                }
                scope.launch(mainDispatcher) {
                    host.onCommand(command) { reply ->
                        scope.launch { conn.sendText(reply) }
                    }
                }
            }
        } finally {
            _clientCount.value = synchronized(wsClients) {
                wsClients.remove(conn)
                wsClients.size
            }
        }
        return true
    }

    private fun hasValidToken(given: String): Boolean {
        val expected = token
        if (expected.isEmpty() || given.isEmpty()) return false
        return MessageDigest.isEqual(
            given.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    private fun respondJson(output: OutputStream, status: Int, json: JSONObject) =
        respondBytes(output, status, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))

    private fun respondBytes(output: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("\r\n")
        }
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        503 -> "Service Unavailable"
        else -> "Error"
    }
}
