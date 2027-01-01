package com.serenity.vpn.vpn

import android.net.LocalSocket
import android.net.LocalSocketAddress
import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class ActiveConnectionInfo(
    val id: String,
    val host: String,
    val port: String,
    val network: String,
    val rule: String,
    val chains: List<String>,
    val uploadBytes: Long,
    val downloadBytes: Long,
) {
    val displayTarget: String
        get() = if (port.isNotBlank()) "$host:$port" else host

    val displayChain: String
        get() = chains.joinToString(" → ")
}

/**
 * Lightweight HTTP/1.0 client over Serenity's internal app-private Unix Domain Socket (`clash_api.sock`).
 * Keeps all TCP ports closed while exposing live connection monitoring and termination (`P3-01`).
 */
object ClashApiSocketClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val STATUS_SPLIT_REGEX = Regex("\\s+")
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024

    suspend fun fetchConnections(socketPath: String): Result<List<ActiveConnectionInfo>> =
        withContext(Dispatchers.IO) {
            runCatchingNonCancelable {
                val raw = sendRequest(socketPath, "GET", "/connections")
                if (raw.statusCode !in 200..299) {
                    error("fetch connections failed: HTTP ${raw.statusCode}")
                }
                parseConnectionsJson(raw.body)
            }
        }

    suspend fun closeConnection(socketPath: String, id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatchingNonCancelable {
                val safeId = id.trim()
                require(
                    safeId.isNotEmpty() &&
                        !safeId.contains('/') &&
                        !safeId.contains('?') &&
                        !safeId.contains('#') &&
                        !safeId.contains("..") &&
                        safeId.none { it.isWhitespace() },
                ) {
                    "invalid connection id"
                }
                val raw = sendRequest(socketPath, "DELETE", "/connections/$safeId")
                if (raw.statusCode !in 200..299) {
                    error("close failed: HTTP ${raw.statusCode}")
                }
            }
        }

    fun parseConnectionsJson(rawJson: String): List<ActiveConnectionInfo> {
        if (rawJson.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyList()
        val array = root["connections"]?.jsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val meta = obj["metadata"] as? JsonObject
            val host = meta?.get("host")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: meta?.get("destinationIP")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: "unknown"
            val port = meta?.get("destinationPort")?.jsonPrimitive?.content.orEmpty()
            val network = meta?.get("network")?.jsonPrimitive?.content?.lowercase(Locale.ROOT).orEmpty()
            val rule = obj["rule"]?.jsonPrimitive?.content.orEmpty()
            val chains = obj["chains"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }.orEmpty()
            val upload = obj["upload"]?.jsonPrimitive?.longOrNull ?: 0L
            val download = obj["download"]?.jsonPrimitive?.longOrNull ?: 0L
            ActiveConnectionInfo(
                id = id,
                host = host,
                port = port,
                network = network,
                rule = rule,
                chains = chains,
                uploadBytes = upload,
                downloadBytes = download,
            )
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "${safe}b"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1fk", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1fm", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2fg", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private data class RawHttpResponse(val statusCode: Int, val body: String)

    private fun sendRequest(socketPath: String, method: String, path: String): RawHttpResponse {
        val socket = LocalSocket()
        return socket.use { s ->
            s.soTimeout = 2500
            s.connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
            val request = "$method $path HTTP/1.0\r\nHost: localhost\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n"
            s.outputStream.write(request.toByteArray(Charsets.UTF_8))
            s.outputStream.flush()
            val (rawBytes, truncated) = readBoundedBytes(s.inputStream)
            if (truncated) error("response exceeded max size (${MAX_RESPONSE_BYTES}B)")
            val headerEnd = indexOfBytes(rawBytes, HEADER_DELIMITER)
            if (headerEnd < 0) return RawHttpResponse(500, "")
            val headers = String(rawBytes, 0, headerEnd, Charsets.ISO_8859_1)
            val statusLine = headers.lineSequence().firstOrNull().orEmpty().trim()
            val statusCode = statusLine.split(STATUS_SPLIT_REGEX).getOrNull(1)?.toIntOrNull() ?: 500
            val bodyBytes = rawBytes.copyOfRange(headerEnd + HEADER_DELIMITER.size, rawBytes.size)
            val isChunked = headers.lineSequence().any { line ->
                val lower = line.lowercase(Locale.US)
                lower.startsWith("transfer-encoding:") && lower.contains("chunked")
            }
            val decodedBytes = if (isChunked) {
                decodeChunkedBytesOrNull(bodyBytes) ?: error("malformed chunked HTTP response")
            } else {
                bodyBytes
            }
            RawHttpResponse(statusCode, String(decodedBytes, Charsets.UTF_8))
        }
    }

    internal fun decodeChunkedBody(raw: String): String =
        decodeChunkedBytesOrNull(raw.toByteArray(Charsets.UTF_8))?.let { String(it, Charsets.UTF_8) }.orEmpty()

    internal fun decodeChunkedBytesOrNull(raw: ByteArray): ByteArray? {
        val out = ByteArrayOutputStream(raw.size)
        var pos = 0
        while (pos < raw.size) {
            val lineEnd = indexOfBytes(raw, CRLF, pos)
            if (lineEnd < 0) return null
            val sizeLine = String(raw, pos, lineEnd - pos, Charsets.ISO_8859_1)
            val sizeHex = sizeLine.substringBefore(';').trim()
            val chunkSize = sizeHex.toIntOrNull(16) ?: return null
            if (chunkSize < 0) return null
            if (chunkSize == 0) return out.toByteArray()
            val dataStart = lineEnd + CRLF.size
            val dataEnd = dataStart + chunkSize
            if (dataEnd > raw.size) return null
            out.write(raw, dataStart, chunkSize)
            pos = dataEnd
            if (pos + CRLF.size > raw.size || raw[pos] != '\r'.code.toByte() || raw[pos + 1] != '\n'.code.toByte()) {
                return null
            }
            pos += CRLF.size
        }
        return null
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int = 0): Int {
        val limit = haystack.size - needle.size
        var i = start
        while (i <= limit) {
            var matched = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
            i++
        }
        return -1
    }

    private val CRLF = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())
    private val HEADER_DELIMITER = byteArrayOf(
        '\r'.code.toByte(),
        '\n'.code.toByte(),
        '\r'.code.toByte(),
        '\n'.code.toByte(),
    )

    private fun readBoundedBytes(stream: InputStream): Pair<ByteArray, Boolean> {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        var truncated = false
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            val remaining = MAX_RESPONSE_BYTES - total
            if (remaining <= 0) {
                truncated = true
                break
            }
            val toWrite = minOf(n, remaining)
            out.write(buf, 0, toWrite)
            total += toWrite
            if (n > remaining) {
                truncated = true
                break
            }
        }
        return out.toByteArray() to truncated
    }
}
