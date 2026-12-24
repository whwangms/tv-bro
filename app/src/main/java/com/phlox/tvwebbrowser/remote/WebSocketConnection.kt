package com.phlox.tvwebbrowser.remote

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.security.MessageDigest

/**
 * Minimal RFC 6455 WebSocket server connection implementation with zero third-party dependencies.
 * Supports handshake key computation, masked client frame decoding (including fragmentation),
 * text frame sending, and ping/pong/close control frames.
 */
class WebSocketConnection(
    private val socket: Socket,
    private val input: InputStream,
    private val output: OutputStream
) {
    private val writeLock = Any()
    @Volatile
    var isClosed = false
        private set

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MAX_FRAME_SIZE = 256 * 1024

        const val OPCODE_CONTINUATION = 0x0
        const val OPCODE_TEXT = 0x1
        const val OPCODE_BINARY = 0x2
        const val OPCODE_CLOSE = 0x8
        const val OPCODE_PING = 0x9
        const val OPCODE_PONG = 0xA

        /** Computes `Sec-WebSocket-Accept` response header value for RFC 6455 handshake */
        fun computeAcceptKey(secWebSocketKey: String): String {
            val digest = MessageDigest.getInstance("SHA-1")
            val hash = digest.digest((secWebSocketKey.trim() + WS_GUID).toByteArray(Charsets.ISO_8859_1))
            return Base64.encodeToString(hash, Base64.NO_WRAP)
        }

        /** Writes the HTTP 101 Switching Protocols response */
        fun writeHandshakeResponse(output: OutputStream, secWebSocketKey: String) {
            val accept = computeAcceptKey(secWebSocketKey)
            val response = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: ").append(accept).append("\r\n")
                append("\r\n")
            }
            output.write(response.toByteArray(Charsets.ISO_8859_1))
            output.flush()
        }
    }

    /**
     * Reads frames until the connection closes, invoking [onTextMessage] for each complete UTF-8 text message.
     * Automatically replies to Ping frames with Pong.
     */
    fun readLoop(onTextMessage: (String) -> Unit) {
        val messageBuffer = ByteArrayOutputStream()
        var accumulatingText = false

        try {
            while (!isClosed) {
                val b0 = input.read()
                if (b0 == -1) break
                val b1 = input.read()
                if (b1 == -1) break

                val fin = (b0 and 0x80) != 0
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var payloadLen = (b1 and 0x7F).toLong()

                if (payloadLen == 126L) {
                    val hi = readExactByte()
                    val lo = readExactByte()
                    payloadLen = ((hi shl 8) or lo).toLong()
                } else if (payloadLen == 127L) {
                    var len = 0L
                    for (i in 0 until 8) {
                        len = (len shl 8) or readExactByte().toLong()
                    }
                    payloadLen = len
                }

                if (payloadLen < 0 || payloadLen > MAX_FRAME_SIZE) {
                    sendClose(1009, "Message too big")
                    break
                }

                val maskKey = if (masked) {
                    ByteArray(4) { readExactByte().toByte() }
                } else {
                    // RFC 6455 requires client-to-server frames to be masked
                    sendClose(1002, "Protocol error: unmasked frame")
                    break
                }

                val payload = ByteArray(payloadLen.toInt())
                readFully(payload)
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }

                when (opcode) {
                    OPCODE_TEXT -> {
                        if (fin) {
                            onTextMessage(String(payload, Charsets.UTF_8))
                        } else {
                            accumulatingText = true
                            messageBuffer.reset()
                            messageBuffer.write(payload)
                        }
                    }
                    OPCODE_CONTINUATION -> {
                        if (accumulatingText) {
                            if (messageBuffer.size() + payload.size > MAX_FRAME_SIZE) {
                                sendClose(1009, "Message too big")
                                break
                            }
                            messageBuffer.write(payload)
                            if (fin) {
                                accumulatingText = false
                                onTextMessage(String(messageBuffer.toByteArray(), Charsets.UTF_8))
                                messageBuffer.reset()
                            }
                        }
                    }
                    OPCODE_PING -> sendFrame(OPCODE_PONG, payload)
                    OPCODE_PONG -> { /* heartbeat acknowledged */ }
                    OPCODE_CLOSE -> {
                        sendClose(1000, "")
                        break
                    }
                    else -> {
                        // ignore unsupported frames (e.g. binary) or close cleanly
                    }
                }
            }
        } catch (_: EOFException) {
            // client closed stream cleanly
        } catch (_: IOException) {
            // socket closed or network error
        } finally {
            close()
        }
    }

    /** Sends a UTF-8 text message frame to the client */
    fun sendText(text: String): Boolean {
        if (isClosed) return false
        return try {
            sendFrame(OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
            true
        } catch (_: IOException) {
            close()
            false
        }
    }

    fun sendClose(code: Int = 1000, reason: String = "") {
        if (isClosed) return
        try {
            val reasonBytes = reason.toByteArray(Charsets.UTF_8)
            val payload = ByteArray(2 + reasonBytes.size)
            payload[0] = ((code shr 8) and 0xFF).toByte()
            payload[1] = (code and 0xFF).toByte()
            System.arraycopy(reasonBytes, 0, payload, 2, reasonBytes.size)
            sendFrame(OPCODE_CLOSE, payload)
        } catch (_: IOException) {
        } finally {
            close()
        }
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        synchronized(writeLock) {
            if (isClosed) return
            output.write(0x80 or (opcode and 0x0F))
            val len = payload.size
            when {
                len <= 125 -> output.write(len)
                len <= 65535 -> {
                    output.write(126)
                    output.write((len shr 8) and 0xFF)
                    output.write(len and 0xFF)
                }
                else -> {
                    output.write(127)
                    val lenLong = len.toLong()
                    for (i in 7 downTo 0) {
                        output.write(((lenLong shr (i * 8)) and 0xFF).toInt())
                    }
                }
            }
            if (payload.isNotEmpty()) output.write(payload)
            output.flush()
        }
    }

    private fun readExactByte(): Int {
        val b = input.read()
        if (b == -1) throw EOFException()
        return b
    }

    private fun readFully(buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read == -1) throw EOFException()
            offset += read
        }
    }
}
