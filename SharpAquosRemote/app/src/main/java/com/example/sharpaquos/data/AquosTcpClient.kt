package com.example.sharpaquos.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.Charset

/**
 * Sharp AQUOS legacy IP-control client.
 * Commands are CR-terminated ASCII strings. Only one request may be in flight,
 * because the TV protocol has no request IDs and responses arrive in order.
 */
class AquosTcpClient(
    private val host: String,
    private val port: Int = 10002,
    private val username: String = "0000",
    private val password: String = "0000",
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 2_500
) : AutoCloseable {
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: BufferedOutputStream? = null
    private val commandLock = Mutex()
    @Volatile private var connected = false

    val isConnected: Boolean get() = connected && socket?.isConnected == true && socket?.isClosed == false

    suspend fun connect(): String = withContext(Dispatchers.IO) {
        commandLock.withLock {
            closeInternal()
            val s = Socket()
            try {
                s.tcpNoDelay = true
                s.soTimeout = readTimeoutMs
                s.connect(InetSocketAddress(host, port), connectTimeoutMs)
                socket = s
                input = BufferedInputStream(s.getInputStream())
                output = BufferedOutputStream(s.getOutputStream())

                // The library used in the original Termux project waits for a Login
                // prompt, sends username/password on separate lines, then sends RSPW2.
                val greeting = readFrameOrTimeout()
                if (greeting.contains("Login", ignoreCase = true)) {
                    writeRaw("$username\n$password\n")
                }
                writeCommand("RSPW2")
                val setupReply = readFrameOrTimeout()
                if (!setupReply.contains("OK", ignoreCase = true)) {
                    throw AquosProtocolException("TV setup was not accepted: ${setupReply.ifBlank { "no response" }}")
                }
                connected = true
                setupReply
            } catch (t: Throwable) {
                closeInternal()
                throw t
            }
        }
    }

    suspend fun queryVolume(): Int = queryNumber("VOLM?", "VOLM") { it in 0..60 }

    suspend fun setVolume(level: Int): String {
        require(level in 0..60) { "Volume must be between 0 and 60." }
        return command("VOLM${level.toString().padStart(2, '0')}")
    }

    suspend fun setPower(on: Boolean): String = command("POWR${if (on) 1 else 0}")
    suspend fun queryPower(): String = command("POWR?")
    suspend fun setMute(muted: Boolean): String = command("MUTE${if (muted) 1 else 2}")
    suspend fun queryMute(): String = command("MUTE?")
    suspend fun setInput(inputNumber: Int): String {
        require(inputNumber in 1..9) { "Input must be between 1 and 9." }
        return command("IAVD$inputNumber")
    }
    suspend fun queryInput(): String = command("IAVD?")
    suspend fun channelUp(): String = command("CHUP0")
    suspend fun channelDown(): String = command("CHDW0")

    /** Sends a raw Sharp command token, e.g. WIDE0. Do not include the CR terminator. */
    suspend fun sendRaw(command: String): String {
        val token = command.trim()
        require(token.isNotEmpty() && token.none { it == '\r' || it == '\n' }) { "Enter one command without line breaks." }
        return command(token)
    }

    suspend fun command(command: String): String = withContext(Dispatchers.IO) {
        commandLock.withLock {
            check(isConnected) { "Not connected to the TV." }
            try {
                writeCommand(command)
                val response = readFrameOrTimeout()
                if (response.contains("ERR", ignoreCase = true)) {
                    throw AquosProtocolException("TV rejected command '$command': $response")
                }
                response
            } catch (t: Throwable) {
                if (t is SocketTimeoutException) {
                    // A timeout can mean the command was accepted but no reply was sent.
                    throw AquosProtocolException("No response from the TV for '$command'.")
                }
                throw t
            }
        }
    }

    private suspend fun queryNumber(command: String, prefix: String, valid: (Int) -> Boolean): Int {
        val response = command(command)
        val value = response.substringAfter(prefix, "").trim().takeWhile { it.isDigit() }.toIntOrNull()
            ?: response.filter { it.isDigit() }.toIntOrNull()
            ?: throw AquosProtocolException("Could not read numeric response: $response")
        if (!valid(value)) throw AquosProtocolException("TV returned an out-of-range value: $value")
        return value
    }

    private fun writeCommand(command: String) = writeRaw("$command   \r")

    private fun writeRaw(value: String) {
        val out = output ?: error("Not connected.")
        out.write(value.toByteArray(Charset.forName("US-ASCII")))
        out.flush()
    }

    /** Reads one CR-terminated protocol frame. */
    private fun readFrameOrTimeout(): String {
        val stream = input ?: error("Not connected.")
        val bytes = ArrayList<Byte>(64)
        while (bytes.size < 4096) {
            val b = stream.read()
            if (b < 0) throw AquosProtocolException("TV closed the connection.")
            if (b == '\r'.code) break
            if (b != '\n'.code) bytes.add(b.toByte())
        }
        return bytes.toByteArray().toString(Charset.forName("US-ASCII")).trim()
    }

    override fun close() {
        closeInternal()
    }

    private fun closeInternal() {
        connected = false
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        input = null
        output = null
    }
}

class AquosProtocolException(message: String) : Exception(message)
