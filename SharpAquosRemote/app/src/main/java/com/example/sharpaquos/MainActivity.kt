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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { AquosRemoteScreen() } }
    }
}

@Composable
private fun AquosRemoteScreen() {
    var host by remember { mutableStateOf("192.168.1.251") }
    var port by remember { mutableStateOf("10002") }
    var loginText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Disconnected") }
    var lastOutput by remember { mutableStateOf("TV response will appear here") }
    var client by remember { mutableStateOf<AquosTcpClient?>(null) }
    var busy by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(20f) }
    var channelNumber by remember { mutableStateOf("1") }
    var wideMode by remember { mutableIntStateOf(0) }
    var sleepTimer by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun showLast(value: String) {
        val visible = value.replace("\r", "").split("\n").lastOrNull { it.isNotBlank() } ?: value
        lastOutput = visible.takeLast(160)
    }

    fun send(command: String) {
        scope.launch {
            try {
                client?.sendLine(command)
                showLast("Sent: ${command.padEnd(8, ' ')}")
            } catch (e: Exception) {
                status = "Send failed: ${e.message}"
                showLast(status)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SHARP AQUOS", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            Text(status, style = MaterialTheme.typography.labelMedium)
        }

        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(host, { host = it }, label = { Text("TV IP") }, singleLine = true,
                        enabled = client == null, modifier = Modifier.weight(1f))
                    OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true,
                        enabled = client == null, modifier = Modifier.width(88.dp))
                    Button(enabled = client == null && !busy && host.isNotBlank() && port.toIntOrNull() != null,
                        onClick = {
                            scope.launch {
                                busy = true
                                status = "Connecting…"
                                val next = AquosTcpClient(host.trim(), port.toInt(),
                                    onData = { chunk -> scope.launch { showLast(chunk) } },
                                    onClosed = { scope.launch { client = null; status = "Disconnected" } },
                                    onError = { message -> scope.launch { status = "Socket error: $message"; showLast(status) } })
                                try {
                                    next.connect()
                                    client = next
                                    status = "Connected"
                                    showLast("TCP connected")
                                } catch (e: Exception) {
                                    next.close()
                                    status = "Connect failed: ${e.message}"
                                    showLast(status)
                                } finally { busy = false }
                            }
                        }) { Text("Connect") }
                    if (client != null) OutlinedButton(onClick = {
                        client?.close()
                        client = null
                        status = "Disconnected"
                        showLast("Disconnected")
                    }) { Text("Off") }
                }
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(lastOutput, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                if (client != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(loginText, { loginText = it }, label = { Text("Username / password") },
                            singleLine = true, modifier = Modifier.weight(1f))
                        Button(enabled = loginText.isNotEmpty(), onClick = {
                            val text = loginText
                            scope.launch {
                                try {
                                    client?.sendLine(text)
                                    loginText = ""
                                    showLast("Login text sent")
                                } catch (e: Exception) { status = "Send failed: ${e.message}" }
                            }
                        }) { Text("Send") }
                    }
                }
            }
        }

        Text("POWER", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { send("POWR1") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Power On") }
            OutlinedButton(onClick = { send("POWR0") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Standby") }
        }

        Text("INPUT", style = MaterialTheme.typography.titleMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { send("ITGD-") }, enabled = client != null, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 3.dp)) { Text("Next") }
                    OutlinedButton(onClick = { send("ITVD-") }, enabled = client != null, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 3.dp)) { Text("TV") }
                    OutlinedButton(onClick = { send("IDEG-") }, enabled = client != null, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 3.dp)) { Text("Digital") }
                }
                Text("Input 1–6", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..6).forEach { n ->
                        FilledTonalButton(onClick = { send("IAVD$n") }, enabled = client != null,
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("$n") }
                    }
                }
            }
        }

        Text("VOLUME & MUTE", style = MaterialTheme.typography.titleMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volume: ${volume.toInt()}")
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { send("MUTE0") }, enabled = client != null) { Text("Mute Toggle") }
                }
                Slider(value = volume, onValueChange = { volume = it }, valueRange = 0f..100f, enabled = client != null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { volume = (volume - 1).coerceAtLeast(0f); send("VOLM${(volume - 1).coerceAtLeast(0f).toInt()}") },
                        enabled = client != null, modifier = Modifier.weight(1f)) { Text("−") }
                    Button(onClick = { send("VOLM${volume.toInt()}") }, enabled = client != null,
                        modifier = Modifier.weight(2f)) { Text("Set Volume") }
                    OutlinedButton(onClick = { volume = (volume + 1).coerceAtMost(100f); send("VOLM${(volume + 1).coerceAtMost(100f).toInt()}") },
                        enabled = client != null, modifier = Modifier.weight(1f)) { Text("+") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { send("MUTE1") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Mute On") }
                    OutlinedButton(onClick = { send("MUTE2") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Mute Off") }
                }
            }
        }

        Text("CHANNELS", style = MaterialTheme.typography.titleMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { send("CHUP-") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Channel Up") }
                    Button(onClick = { send("CHDW-") }, enabled = client != null, modifier = Modifier.weight(1f)) { Text("Channel Down") }
                }
                OutlinedTextField(channelNumber, { channelNumber = it.filter(Char::isDigit).take(3) },
                    label = { Text("Digital channel (0–999)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), enabled = client != null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { send("CTBD${channelNumber.toIntOrNull() ?: 0}") }, enabled = client != null && channelNumber.isNotEmpty(),
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp)) { Text("Terrestrial") }
                    OutlinedButton(onClick = { send("CBSD${channelNumber.toIntOrNull() ?: 0}") }, enabled = client != null && channelNumber.isNotEmpty(),
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp)) { Text("BS") }
                    OutlinedButton(onClick = { send("CCSD${channelNumber.toIntOrNull() ?: 0}") }, enabled = client != null && channelNumber.isNotEmpty(),
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp)) { Text("CS") }
                }
            }
        }

        Text("SCREEN SIZE", style = MaterialTheme.typography.titleMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mode: $wideMode")
                (0..11).chunked(6).forEach { modes ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        modes.forEach { mode ->
                            FilledTonalButton(onClick = { wideMode = mode; send("WIDE$mode") }, enabled = client != null,
                                modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("$mode") }
                        }
                    }
                }
            }
        }

        Text("SLEEP TIMER", style = MaterialTheme.typography.titleMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (sleepTimer == 0) "Off" else "${sleepTimer * 30} minutes")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    (0..6).forEach { timer ->
                        FilledTonalButton(onClick = { sleepTimer = timer; send("OFTM$timer") }, enabled = client != null,
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 1.dp)) {
                            Text(if (timer == 0) "Off" else "${timer * 30}")
                        }
                    }
                }
            }
        }

        OutlinedButton(onClick = { send("RSPW2") }, enabled = client != null, modifier = Modifier.fillMaxWidth()) {
            Text("Keep Network On in Standby")
        }
    }
}
