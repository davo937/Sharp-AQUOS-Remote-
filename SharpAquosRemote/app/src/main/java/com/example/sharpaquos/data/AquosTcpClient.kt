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
import java.nio.charset.StandardCharsets

class AquosTcpClient(
    private val host: String,
    private val port: Int = 10002,
    private val username: String = "0000",
    private val password: String = "0000",
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 5_000
) : AutoCloseable {
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: BufferedOutputStream? = null
    private val commandLock = Mutex()
    @Volatile private var connected = false

    val isConnected: Boolean
        get() = connected && socket?.isConnected == true && socket?.isClosed == false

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

                // Sharp prompts may arrive without CR/LF terminators.
                readUntil("Username:", "Login:")
                writeRaw("$username\n")
                readUntil("Password:")
                writeRaw("$password\n")

                // RSPW2 enables network control in standby; wait for the TV's reply.
                writeCommand("RSPW2")
                val reply = readFrame()
                if (!reply.contains("OK", ignoreCase = true)) {
                    throw AquosProtocolException("TV did not accept connection setup: ${reply.ifBlank { "no response" }}")
                }
                connected = true
                reply
            } catch (t: Throwable) {
                closeInternal()
                if (t is SocketTimeoutException) {
                    throw AquosProtocolException("Timed out waiting for the TV login prompt or acknowledgement.")
                }
                throw t
            }
        }
    }

    suspend fun queryVolume(): Int {
        val response = command("VOLM?")
        val value = response.filter { it.isDigit() }.toIntOrNull()
            ?: throw AquosProtocolException("Could not read volume from TV response: $response")
        if (value !in 0..100) throw AquosProtocolException("TV returned an invalid volume: $value")
        return value
    }

    suspend fun setVolume(level: Int): String {
        require(level in 0..100) { "Volume must be between 0 and 100." }
        return command("VOLM$level")
    }

    suspend fun setPower(on: Boolean): String = command("POWR${if (on) 1 else 0}")
    suspend fun queryPower(): String = command("POWR?")
    suspend fun setMute(muted: Boolean): String = command("MUTE${if (muted) 1 else 2}")
    suspend fun toggleMute(): String = command("MUTE0")
    suspend fun queryMute(): String = command("MUTE?")
    suspend fun setInput(inputNumber: Int): String {
        require(inputNumber in 1..6) { "Input must be between 1 and 6." }
        return command("IAVD$inputNumber")
    }
    suspend fun setDigitalTvInput(): String = command("ITGD-")
    suspend fun setVideoInput(): String = command("ITVD-")
    suspend fun setDigitalExternalInput(): String = command("IDEG-")
    suspend fun channelUp(): String = command("CHUP-")
    suspend fun channelDown(): String = command("CHDW-")
    suspend fun queryWideMode(): String = command("WIDE?")
    suspend fun setWideMode(mode: Int): String {
        require(mode in 0..11) { "Wide mode must be between 0 and 11." }
        return command("WIDE$mode")
    }

    suspend fun sendRaw(token: String): String {
        val value = token.trim()
        require(value.length in 5..8 && value.none { it == '\r' || it == '\n' }) {
            "Enter one command token without line breaks."
        }
        return command(value)
    }

    suspend fun command(token: String): String = withContext(Dispatchers.IO) {
        commandLock.withLock {
            check(isConnected) { "Not connected to the TV." }
            try {
                writeCommand(token)
                val response = readFrame()
                if (response.contains("ERR", ignoreCase = true)) {
                    throw AquosProtocolException("TV rejected '$token': $response")
                }
                response
            } catch (t: SocketTimeoutException) {
                throw AquosProtocolException("No response from the TV for '$token'.")
            }
        }
    }

    private fun writeCommand(token: String) {
        require(token.length >= 5) { "Command must contain a four-character code and parameter." }
        val code = token.substring(0, 4)
        val parameter = token.substring(4).padEnd(4, ' ').take(4)
        writeRaw(code + parameter + "\r")
    }

    private fun writeRaw(value: String) {
        val out = output ?: error("Not connected.")
        out.write(value.toByteArray(StandardCharsets.US_ASCII))
        out.flush()
    }

    private fun readFrame(): String {
        val stream = input ?: error("Not connected.")
        val bytes = StringBuilder()
        while (bytes.length < 4096) {
            val b = stream.read()
            if (b < 0) throw AquosProtocolException("TV closed the connection.")
            if (b == '\r'.code) return bytes.toString().trim()
            if (b != '\n'.code) bytes.append(b.toChar())
        }
        throw AquosProtocolException("TV response exceeded the expected length.")
    }

    private fun readUntil(vararg markers: String): String {
        val stream = input ?: error("Not connected.")
        val received = StringBuilder()
        while (received.length < 1024) {
            val b = stream.read()
            if (b < 0) throw AquosProtocolException("TV closed the connection during login.")
            received.append(b.toChar())
            val text = received.toString()
            if (markers.any { text.contains(it, ignoreCase = true) }) return text
        }
        throw AquosProtocolException("Unexpected login prompt: $received")
    }

    override fun close() = closeInternal()

    private fun closeInternal() {
        connected = false
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        input = null
        output = null
    }
}

class AquosProtocolException(message: String) : Exception(message)
