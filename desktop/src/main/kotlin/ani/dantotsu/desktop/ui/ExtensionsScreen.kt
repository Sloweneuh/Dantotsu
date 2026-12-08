package ani.dantotsu.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.DesktopApp
import ani.dantotsu.desktop.extension.ExtensionManager
import ani.dantotsu.desktop.extension.LoadedExtension
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
fun ExtensionIcon(extension: LoadedExtension, modifier: Modifier = Modifier) {
    val image = remember(extension.apk) { extension.icon?.let { runCatching { decodeImage(it) }.getOrNull() } }
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.clip(RoundedCornerShape(6.dp)))
    } else {
        Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.secondaryContainer))
    }
}

@Composable
fun ExtensionsScreen() {
    val entries by ExtensionManager.entries.collectAsState()
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Extensions", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                runCatching { Desktop.getDesktop().open(File(DesktopApp.dataDir, "extensions").apply { mkdirs() }) }
            }) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open folder")
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = { pickApks().forEach(ExtensionManager::install) }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add APK")
            }
        }
        Text(
            "Aniyomi and Mihon extension APKs run here as on Android. The first start of each one takes a few seconds while it's converted.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = { it.apk.path }) { entry -> ExtensionRow(entry) }
        }
    }
}

@Composable
private fun ExtensionRow(entry: ExtensionManager.Entry) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            when (entry) {
                is ExtensionManager.Loaded -> {
                    val ext = entry.extension
                    ExtensionIcon(ext, Modifier.size(40.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ext.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${ext.versionName} · ${entry.sources.size} source${if (entry.sources.size == 1) "" else "s"} · " +
                                entry.sources.map { it.lang }.distinct().joinToString(", ") { it.uppercase() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AssistChip(onClick = {}, label = { Text(if (ext.isAnime) "Anime" else "Manga") })
                    if (ext.nsfw) {
                        Spacer(Modifier.width(8.dp))
                        AssistChip(onClick = {}, label = { Text("18+") })
                    }
                }
                is ExtensionManager.Loading -> {
                    CircularProgressIndicator(Modifier.size(40.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(entry.apk.name, Modifier.weight(1f))
                }
                is ExtensionManager.Failed -> {
                    Box(Modifier.size(40.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.apk.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Couldn't load: ${entry.error.message ?: entry.error}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                        )
                    }
                }
            }
            IconButton(onClick = { ExtensionManager.uninstall(entry) }) {
                Icon(Icons.Default.Delete, contentDescription = "Remove")
            }
        }
    }
}

private fun pickApks(): List<File> {
    val dialog = FileDialog(null as Frame?, "Add extension APKs", FileDialog.LOAD).apply {
        isMultipleMode = true
        file = "*.apk"
        setFilenameFilter { _, name -> name.endsWith(".apk", ignoreCase = true) }
        isVisible = true
    }
    return dialog.files.orEmpty().toList()
}
