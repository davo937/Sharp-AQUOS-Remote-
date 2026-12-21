package com.example.sharpaquos.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

class AquosTcpClient(
    private val host: String,
    private val port: Int = 10002,
    private val onData: (String) -> Unit,
    private val onClosed: () -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    @Volatile private var socket: Socket? = null
    @Volatile private var output: BufferedOutputStream? = null
    @Volatile private var connected = false

    val isConnected: Boolean
        get() = connected && socket?.isConnected == true && socket?.isClosed == false

    suspend fun connect() = withContext(Dispatchers.IO) {
        close()
        val s = Socket()
        s.tcpNoDelay = true
        s.connect(InetSocketAddress(host, port), 5_000)
        socket = s
        output = BufferedOutputStream(s.getOutputStream())
        connected = true
        Thread({
            try {
                val input = BufferedInputStream(s.getInputStream())
                val buffer = ByteArray(2048)
                while (isConnected) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) onData(String(buffer, 0, count, StandardCharsets.UTF_8))
                }
            } catch (e: Exception) {
                if (isConnected) onError(e.message ?: "Socket read error")
            } finally {
                connected = false
                try { s.close() } catch (_: Exception) { }
                onClosed()
            }
        }, "AQUOS-TCP-reader").apply { isDaemon = true; start() }
    }

    suspend fun sendLine(line: String) = withContext(Dispatchers.IO) {
        check(isConnected) { "Not connected to the TV." }
        require(line.none { it == '\r' || it == '\n' }) { "Enter one line at a time." }
        // AQUOS commands are an 8-character payload. Preserve non-command
        // interactive input (such as username/password) exactly as typed.
        val commandCodes = setOf("POWR", "VOLM", "MUTE", "IAVD", "ITGD", "ITVD", "IDEG", "CHUP", "CHDW", "CTBD", "CBSD", "CCSD", "WIDE", "OFTM", "CLCP", "RSPW")\n        val command = line.length in 5..8 && line.take(4) in commandCodes
        val payload = if (command) line.padEnd(8, ' ') else line
        require(!command || payload.length == 8) { "AQUOS commands must be 8 characters." }
        val out = output ?: error("Not connected.")
        out.write((payload + "\r").toByteArray(StandardCharsets.UTF_8))
        out.flush()
    }

    override fun close() {
        connected = false
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        output = null
    }
}
