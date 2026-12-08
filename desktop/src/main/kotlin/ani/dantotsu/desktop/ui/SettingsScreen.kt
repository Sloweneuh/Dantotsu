package ani.dantotsu.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.DesktopApp
import ani.dantotsu.desktop.Settings

@Composable
fun SettingsScreen() {
    val s by Settings.state.collectAsState()
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        PathField("mpv (player)", s.mpvPath, "Found on PATH: ${Settings.executable("", "mpv")?.path ?: "no"}") { v -> Settings.update { it.copy(mpvPath = v) } }
        PathField("ffmpeg (downloads)", s.ffmpegPath, "Found on PATH: ${Settings.executable("", "ffmpeg")?.path ?: "no"}") { v -> Settings.update { it.copy(ffmpegPath = v) } }
        PathField("Download folder", s.downloadDir, "Default: ${Settings.downloadDir}") { v -> Settings.update { it.copy(downloadDir = v) } }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Show 18+ extensions", modifier = Modifier.width(380.dp))
            Switch(checked = s.showNsfw, onCheckedChange = { v -> Settings.update { it.copy(showNsfw = v) } })
        }
        Text(
            "Data folder: ${DesktopApp.dataDir}  ·  ${DesktopApp.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 32.dp),
        )
    }
}

@Composable
private fun PathField(label: String, value: String, hint: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = { Text(hint) },
        singleLine = true,
        modifier = Modifier.padding(top = 16.dp).width(560.dp),
    )
}
