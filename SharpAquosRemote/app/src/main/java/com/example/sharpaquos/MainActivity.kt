package com.example.sharpaquos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.sharpaquos.data.AquosTcpClient
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { TerminalScreen() } }
    }
}

@Composable
private fun TerminalScreen() {
    var host by remember { mutableStateOf("192.168.1.251") }
    var port by remember { mutableStateOf("10002") }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Disconnected") }
    var client by remember { mutableStateOf<AquosTcpClient?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun append(value: String) { output += value }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AQUOS Remote — TCP Terminal", style = MaterialTheme.typography.headlineSmall)
        Text("Sharp LC-55LE653U · raw TCP · port 10002", style = MaterialTheme.typography.bodySmall)

        ElevatedCard {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it }, label = { Text("TV IP address") }, singleLine = true, enabled = client == null, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true, enabled = client == null, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = client == null && !busy && host.isNotBlank() && port.toIntOrNull() != null, onClick = {
                        scope.launch {
                            busy = true
                            status = "Connecting…"
                            val next = AquosTcpClient(host.trim(), port.toInt(),
                                onData = { chunk -> scope.launch { append(chunk) } },
                                onClosed = { scope.launch { client = null; status = "Connection closed" } },
                                onError = { message -> scope.launch { status = "Socket error: $message" } }
                            )
                            try {
                                next.connect()
                                client = next
                                status = "Connected"
                                append("[TCP connected]\\n")
                            } catch (e: Exception) {
                                next.close()
                                status = "Connect failed: ${e.message}"
                            } finally { busy = false }
                        }
                    }) { Text("Connect") }
                    OutlinedButton(enabled = client != null, onClick = {
                        client?.close()
                        client = null
                        status = "Disconnected"
                        append("\\n[TCP disconnected]\\n")
                    }) { Text("Disconnect") }
                    Text(status, modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Text("TV output", style = MaterialTheme.typography.titleMedium)
        Box(
            Modifier.fillMaxWidth().height(300.dp).background(Color(0xFF101410)).padding(10.dp)
        ) {
            Text(output, color = Color(0xFFB8F5B8), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.verticalScroll(scroll))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(input, { input = it }, label = { Text("Type username, password, or command") },
                singleLine = true, enabled = client != null, modifier = Modifier.weight(1f))
            Button(enabled = client != null && input.isNotEmpty(), onClick = {
                val line = input
                scope.launch {
                    try {
                        client?.sendLine(line)
                        append("\\n> $line\\n")
                        input = ""
                    } catch (e: Exception) { status = "Send failed: ${e.message}" }
                }
            }) { Text("Send") }
        }

        Text("Command shortcuts", style = MaterialTheme.typography.titleMedium)
        Text("Short AQUOS commands are padded on the right to 8 characters, then terminated with CR. Login text is sent unchanged.")
        val commands = listOf("Power on" to "POWR1", "Power off" to "POWR0", "Volume query" to "VOLM?", "Channel up" to "CHUP-", "Channel down" to "CHDW-", "Mute toggle" to "MUTE0")
        commands.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (label, command) ->
                    OutlinedButton(enabled = client != null, onClick = {
                        scope.launch {
                            try {
                                client?.sendLine(command)
                                append("\\n> ${command.padEnd(8, ' ')}\\n")
                            } catch (e: Exception) { status = "Send failed: ${e.message}" }
                        }
                    }, modifier = Modifier.weight(1f)) { Text(label) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { output = "" }) { Text("Clear output") }
            TextButton(onClick = { input = "" }) { Text("Clear input") }
        }
    }
}
