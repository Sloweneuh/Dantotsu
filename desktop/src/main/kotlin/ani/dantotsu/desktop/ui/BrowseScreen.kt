package ani.dantotsu.desktop.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.Settings
import ani.dantotsu.desktop.extension.ExtensionManager
import ani.dantotsu.desktop.source.CatalogSource
import ani.dantotsu.desktop.source.Entry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What a browse page shows; kept while the user opens titles and comes back. */
class BrowseModel(val anime: Boolean) {
    enum class Mode { Popular, Latest, Search }

    var sourceId by mutableStateOf<Long?>(null)
    var mode by mutableStateOf(Mode.Popular)
    var query by mutableStateOf("")
    val results = mutableStateListOf<Entry>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var page = 0
    private var hasNext = true
    private var job: Job? = null

    fun source(): CatalogSource? = ExtensionManager.sources.firstOrNull { it.id == sourceId }

    fun reload(scope: CoroutineScope) {
        job?.cancel()
        results.clear()
        page = 0
        hasNext = true
        error = null
        loadMore(scope)
    }

    fun loadMore(scope: CoroutineScope) {
        val source = source() ?: return
        if (loading || !hasNext) return
        loading = true
        job = scope.launch {
            try {
                val next = page + 1
                val result = when (mode) {
                    Mode.Popular -> source.popular(next)
                    Mode.Latest -> source.latest(next)
                    Mode.Search -> source.search(query, next)
                }
                page = next
                hasNext = result.hasNext && result.entries.isNotEmpty()
                val seen = results.mapTo(HashSet()) { it.title to it.cover }
                results += result.entries.filter { (it.title to it.cover) !in seen }
            } catch (e: Exception) {
                error = e.message ?: e.toString()
                hasNext = false
            } finally {
                loading = false
            }
        }
    }
}

@Composable
fun BrowseScreen(model: BrowseModel, navigator: Navigator) {
    val scope = rememberCoroutineScope()
    val entries by ExtensionManager.entries.collectAsState()
    val settings by Settings.state.collectAsState()
    val sources = entries.filterIsInstance<ExtensionManager.Loaded>()
        .filter { it.extension.isAnime == model.anime && (settings.showNsfw || !it.extension.nsfw) }
        .flatMap { it.sources }
    val source = sources.firstOrNull { it.id == model.sourceId }

    // First visit, or the chosen source went away: pick the first English one.
    LaunchedEffect(sources.map { it.id }) {
        if (source == null && sources.isNotEmpty()) {
            model.sourceId = (sources.firstOrNull { it.lang == "en" } ?: sources.first()).id
            model.reload(scope)
        }
    }

    Row(Modifier.fillMaxSize()) {
        // Sources pane: always visible on desktop, where a phone would use a picker.
        Column(Modifier.width(240.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))) {
            Text(
                if (model.anime) "Anime sources" else "Manga sources",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(16.dp),
            )
            if (sources.isEmpty()) {
                Text(
                    "No ${if (model.anime) "anime" else "manga"} extensions yet. Add some from Extensions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            LazyColumn {
                items(sources, key = { it.id }) { s ->
                    val selected = s.id == model.sourceId
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                model.sourceId = s.id
                                model.reload(scope)
                            }
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExtensionIcon(s.extension, Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            Text(s.lang.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = model.query,
                    onValueChange = { model.query = it },
                    singleLine = true,
                    placeholder = { Text("Search ${source?.name ?: ""}") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.width(420.dp).onKeyEvent {
                        if (it.key == Key.Enter && model.query.isNotBlank()) {
                            model.mode = BrowseModel.Mode.Search
                            model.reload(scope)
                            true
                        } else false
                    },
                )
                Spacer(Modifier.width(16.dp))
                FilterChip(
                    selected = model.mode == BrowseModel.Mode.Popular,
                    onClick = { model.mode = BrowseModel.Mode.Popular; model.reload(scope) },
                    label = { Text("Popular") },
                )
                Spacer(Modifier.width(8.dp))
                if (source?.supportsLatest == true) {
                    FilterChip(
                        selected = model.mode == BrowseModel.Mode.Latest,
                        onClick = { model.mode = BrowseModel.Mode.Latest; model.reload(scope) },
                        label = { Text("Latest") },
                    )
                }
            }
            HorizontalDivider()
            ResultGrid(model, source, navigator, scope)
        }
    }
}

@Composable
private fun ResultGrid(model: BrowseModel, source: CatalogSource?, navigator: Navigator, scope: CoroutineScope) {
    val state = rememberLazyGridState()
    // Next page when the last rows come into view.
    LaunchedEffect(state, model.sourceId, model.mode) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index to state.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (last != null && last >= total - 6) model.loadMore(scope) }
    }
    if (source == null) return
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        state = state,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(model.results, key = { i, e -> "$i-${e.title}" }) { _, entry ->
            EntryCard(source, entry) { navigator.push(Screen.Media(source, entry)) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
                when {
                    model.loading -> CircularProgressIndicator()
                    model.error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model.error!!, color = MaterialTheme.colorScheme.error, maxLines = 2)
                        TextButton(onClick = { model.reload(scope) }) { Text("Retry") }
                    }
                    model.results.isEmpty() -> Text("Nothing found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun EntryCard(source: CatalogSource, entry: Entry, onClick: () -> Unit) {
    val interaction = androidx.compose.runtime.remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(Modifier.hoverable(interaction).clickable(onClick = onClick)) {
        CoverImage(
            source, entry.cover,
            Modifier.fillMaxWidth().aspectRatio(0.7f).clip(RoundedCornerShape(12.dp)).scale(if (hovered) 1.03f else 1f),
        )
        Text(
            entry.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = if (hovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
