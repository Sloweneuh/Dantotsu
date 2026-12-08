package ani.dantotsu.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.Settings
import ani.dantotsu.desktop.download.Downloads
import java.awt.Desktop

@Composable
fun DownloadsScreen() {
    val jobs by Downloads.jobs.collectAsState()
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Downloads", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { runCatching { Desktop.getDesktop().open(Settings.downloadDir.apply { mkdirs() }) } }) {
                Text("Open folder")
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = Downloads::clearFinished) { Text("Clear finished") }
        }
        if (jobs.isEmpty()) {
            Text(
                "Nothing downloading. Pick an episode, then Download next to a video.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
            items(jobs.reversed(), key = { it.id }) { job ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(job.title, style = MaterialTheme.typography.titleSmall)
                                Text(job.episode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            when (job.status) {
                                Downloads.Status.Running -> TextButton(onClick = { Downloads.cancel(job) }) { Text("Cancel") }
                                Downloads.Status.Done -> TextButton(onClick = { runCatching { Desktop.getDesktop().open(job.file) } }) { Text("Open") }
                                Downloads.Status.Failed -> Text("Failed", color = MaterialTheme.colorScheme.error)
                                Downloads.Status.Cancelled -> Text("Cancelled", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (job.status == Downloads.Status.Running) {
                            val p = job.progress
                            if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                            else LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        job.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                    }
                }
            }
        }
    }
}
