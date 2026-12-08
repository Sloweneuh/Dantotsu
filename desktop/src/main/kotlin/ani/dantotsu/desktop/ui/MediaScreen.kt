package ani.dantotsu.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.download.Downloads
import ani.dantotsu.desktop.player.ExternalPlayer
import ani.dantotsu.desktop.source.CatalogSource
import ani.dantotsu.desktop.source.Details
import ani.dantotsu.desktop.source.Item
import eu.kanade.tachiyomi.animesource.model.Video
import java.text.DateFormat
import java.util.Date

@Composable
fun MediaScreen(screen: Screen.Media, navigator: Navigator) {
    var details by remember(screen) { mutableStateOf<Details?>(null) }
    var error by remember(screen) { mutableStateOf<String?>(null) }
    var attempt by remember(screen) { mutableStateOf(0) }
    LaunchedEffect(screen, attempt) {
        error = null
        details = runCatching { screen.source.details(screen.entry) }
            .onFailure { error = it.message ?: it.toString() }.getOrNull()
    }
    var descending by remember { mutableStateOf(true) }
    var picking by remember(screen) { mutableStateOf<Item?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(screen.source.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            // Info column on the left, the list beside it: a wide window has room for both.
            Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                val d = details
                CoverImage(
                    screen.source, d?.entry?.cover ?: screen.entry.cover,
                    Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(16.dp)),
                )
                Spacer(Modifier.height(16.dp))
                Text(d?.entry?.title ?: screen.entry.title, style = MaterialTheme.typography.headlineSmall)
                d?.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                if (d != null && d.genres.isNotEmpty()) Genres(d.genres)
                d?.description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val d = details
                when {
                    error != null -> Column {
                        Text(error!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { attempt++ }) { Text("Retry") }
                    }
                    d == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${d.items.size} ${if (screen.source.isAnime) "episodes" else "chapters"}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { descending = !descending }) {
                                Icon(Icons.Default.SwapVert, contentDescription = "Reverse order")
                            }
                        }
                        HorizontalDivider()
                        // Sources list newest first; keep their order, just flip it on request.
                        val items = if (descending) d.items.withIndex().toList() else d.items.withIndex().reversed()
                        LazyColumn {
                            itemsIndexed(items, key = { _, it -> it.index }) { _, (index, item) ->
                                ItemRow(item) {
                                    when (val source = screen.source) {
                                        is CatalogSource.Anime -> picking = item
                                        is CatalogSource.Manga -> navigator.push(Screen.Reader(source, d, index))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val episode = picking
    val anime = screen.source as? CatalogSource.Anime
    if (episode != null && anime != null) {
        VideoDialog(anime, details?.entry?.title ?: screen.entry.title, episode) { picking = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Genres(genres: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
        genres.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
    }
}

@Composable
private fun ItemRow(item: Item, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp)) {
        Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val meta = listOfNotNull(
            item.date.takeIf { it > 0 }?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) },
            item.scanlator?.takeIf { it.isNotBlank() },
        )
        if (meta.isNotEmpty()) {
            Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The episode's videos, with play and download for each: the desktop version of the server sheet. */
@Composable
private fun VideoDialog(source: CatalogSource.Anime, title: String, episode: Item, onDismiss: () -> Unit) {
    var videos by remember(episode) { mutableStateOf<List<Video>?>(null) }
    var error by remember(episode) { mutableStateOf<String?>(null) }
    var message by remember(episode) { mutableStateOf<String?>(null) }
    LaunchedEffect(episode) {
        videos = runCatching { source.videos(episode) }.onFailure { error = it.message ?: it.toString() }.getOrNull()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(episode.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(560.dp).heightIn(max = 480.dp)) {
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
                val list = videos
                when {
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                    list == null -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp)) }
                    list.isEmpty() -> Text("No video found for this episode.")
                    else -> LazyColumn {
                        itemsIndexed(list) { _, video ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(video.videoTitle, style = MaterialTheme.typography.bodyMedium)
                                    val extras = listOfNotNull(
                                        video.subtitleTracks.size.takeIf { it > 0 }?.let { "$it subtitle${if (it > 1) "s" else ""}" },
                                        video.audioTracks.size.takeIf { it > 0 }?.let { "$it audio" },
                                    )
                                    if (extras.isNotEmpty()) Text(extras.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    message = runCatching { ExternalPlayer.play(source, video, "$title - ${episode.name}") }
                                        .fold({ "Opening in the player…" }, { it.message })
                                }) { Text("Play") }
                                OutlinedButton(onClick = {
                                    message = runCatching { Downloads.start(source, video, title, episode.name) }
                                        .fold({ "Download started: see Downloads." }, { it.message })
                                }) { Text("Download") }
                            }
                        }
                    }
                }
            }
        },
    )
}
