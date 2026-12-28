package app.einkradio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.einkradio.Cast

/** The list of cast devices on this network, and a way to bring the music back to the phone. */
@Composable
fun CastDialog(onDismiss: () -> Unit) {
    val devices by Cast.devices.collectAsState()
    val current by Cast.deviceName.collectAsState()
    DisposableEffect(Unit) {
        Cast.startDiscovery()
        onDispose { Cast.stopDiscovery() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(current?.let { "Casting to $it" } ?: "Cast to") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current != null) {
                    Btn("Stop casting", Modifier.fillMaxWidth(), selected = true) {
                        Cast.disconnect()
                        onDismiss()
                    }
                } else if (devices.isEmpty()) {
                    Text("Looking for devices… They need to be on the same Wi-Fi network as this phone.")
                }
                devices.filter { it.name != current }.forEach { device ->
                    Btn(device.name, Modifier.fillMaxWidth()) {
                        Cast.connect(device)
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
