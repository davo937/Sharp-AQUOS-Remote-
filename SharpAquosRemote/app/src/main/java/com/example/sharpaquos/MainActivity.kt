package com.example.sharpaquos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.sharpaquos.data.AquosTcpClient
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { RemoteScreen() } }
    }
}

@Composable
private fun RemoteScreen() {
    var host by remember { mutableStateOf("192.168.1.251") }
    var port by remember { mutableStateOf("10002") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var client by remember { mutableStateOf<AquosTcpClient?>(null) }
    var connected by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(20f) }
    var status by remember { mutableStateOf("Disconnected") }
    var busy by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()

    fun log(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        history.add(0, "$stamp  $message")
        if (history.size > 100) history.removeAt(history.lastIndex)
    }

    fun runCommand(label: String, action: suspend (AquosTcpClient) -> String) {
        val active = client
        if (active == null || !connected || busy) return
        scope.launch {
            busy = true
            try {
                val response = action(active)
                status = "Connected"
                log("$label → ${response.ifBlank { "sent" }}")
            } catch (e: Exception) {
                status = e.message ?: "Command failed"
                log("$label failed: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("AQUOS Remote", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Sharp LC-55LE653U",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AssistChip(onClick = {}, label = { Text(if (connected) "Connected" else "Offline") })
        }

        ElevatedCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    host, { host = it }, label = { Text("TV IP address") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !connected
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        port, { port = it }, label = { Text("Port") },
                        singleLine = true, modifier = Modifier.weight(1f), enabled = !connected
                    )
                    OutlinedTextField(
                        username, { username = it }, label = { Text("Username") },
                        singleLine = true, modifier = Modifier.weight(1f), enabled = !connected
                    )
                }
                OutlinedTextField(
                    password, { password = it }, label = { Text("Password") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !connected
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !connected && !busy && host.isNotBlank() && port.toIntOrNull() != null,
                        onClick = {
                            scope.launch {
                                busy = true
                                status = "Connecting…"
                                val next = AquosTcpClient(host.trim(), port.toInt(), username, password)
                                try {
                                    val reply = next.connect()
                                    client = next
                                    connected = true
                                    status = "Connected"
                                    log("Connected: ${reply.ifBlank { "OK" }}")
                                } catch (e: Exception) {
                                    next.close()
                                    status = e.message ?: "Connection failed"
                                    log("Connection failed: ${e.message}")
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    ) { Text("Connect") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = {
                            client?.close()
                            client = null
                            connected = false
                            status = "Disconnected"
                            log("Disconnected")
                        }
                    ) { Text("Disconnect") }
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Enter the TV's configured login credentials. They are not prefilled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ElevatedCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Volume", style = MaterialTheme.typography.titleMedium)
                Text(volume.toInt().toString(), style = MaterialTheme.typography.displaySmall)
                Slider(
                    value = volume,
                    onValueChange = { volume = it },
                    valueRange = 0f..100f,
                    enabled = connected && !busy,
                    onValueChangeFinished = {
                        runCommand("Set volume ${volume.toInt()}") { it.setVolume(volume.toInt()) }
                    }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = {
                            runCommand("Volume −1") {
                                val v = it.queryVolume()
                                val next = (v - 1).coerceAtLeast(0)
                                volume = next.toFloat()
                                it.setVolume(next)
                            }
                        }
                    ) { Text("−") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = {
                            runCommand("Read volume") {
                                val v = it.queryVolume()
                                volume = v.toFloat()
                                "VOLM$v"
                            }
                        }
                    ) { Text("Read") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = {
                            runCommand("Volume +1") {
                                val v = it.queryVolume()
                                val next = (v + 1).coerceAtMost(100)
                                volume = next.toFloat()
                                it.setVolume(next)
                            }
                        }
                    ) { Text("+") }
                }
            }
        }

        ElevatedCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("TV controls", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = connected && !busy,
                        onClick = { runCommand("Power on") { it.setPower(true) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Power on") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = { runCommand("Power off") { it.setPower(false) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Power off") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = { runCommand("Mute") { it.setMute(true) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Mute") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = { runCommand("Unmute") { it.setMute(false) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Unmute") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = { runCommand("Channel down") { it.channelDown() } },
                        modifier = Modifier.weight(1f)
                    ) { Text("CH −") }
                    OutlinedButton(
                        enabled = connected && !busy,
                        onClick = { runCommand("Channel up") { it.channelUp() } },
                        modifier = Modifier.weight(1f)
                    ) { Text("CH +") }
                }

                HorizontalDivider()
                Text("Inputs", style = MaterialTheme.typography.labelLarge)
                (1..6).chunked(3).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { n ->
                            FilledTonalButton(
                                enabled = connected && !busy,
                                onClick = { runCommand("HDMI/input $n") { it.setInput(n) } },
                                modifier = Modifier.weight(1f)
                            ) { Text("$n") }
                        }
                    }
                }
                OutlinedButton(
                    enabled = connected && !busy,
                    onClick = { runCommand("Digital TV input") { it.setDigitalTvInput() } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Digital TV (ITGD)") }
                OutlinedButton(
                    enabled = connected && !busy,
                    onClick = { runCommand("Video input") { it.setVideoInput() } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Video (ITVD)") }
                OutlinedButton(
                    enabled = connected && !busy,
                    onClick = { runCommand("Digital external input") { it.setDigitalExternalInput() } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Digital external (IDEG)") }
            }
        }

        ElevatedCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Command history", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { history.clear() }) { Text("Clear") }
                }
                if (history.isEmpty()) {
                    Text("Commands will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                history.take(30).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        Text(
            "Picture modes, custom buttons, macros, and automatic discovery are planned for a later update.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
