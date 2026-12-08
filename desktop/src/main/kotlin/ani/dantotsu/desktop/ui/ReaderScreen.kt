package ani.dantotsu.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.launch

/** Continuous vertical reader: pages stacked at a readable width, keyboard and wheel scrolling. */
@Composable
fun ReaderScreen(screen: Screen.Reader, navigator: Navigator) {
    val chapter = screen.details.items[screen.index]
    var pages by remember(screen) { mutableStateOf<List<Page>?>(null) }
    var error by remember(screen) { mutableStateOf<String?>(null) }
    LaunchedEffect(screen) {
        pages = runCatching { screen.source.pages(chapter) }.onFailure { error = it.message ?: it.toString() }.getOrNull()
    }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(screen) { focus.requestFocus() }
    // Items are newest first: the next chapter is the one above.
    val next = (screen.index - 1).takeIf { it >= 0 }
    val previous = (screen.index + 1).takeIf { it < screen.details.items.size }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = 600f
            when (e.key) {
                Key.DirectionDown, Key.J -> scope.launch { state.animateScrollBy(step / 2) }
                Key.DirectionUp, Key.K -> scope.launch { state.animateScrollBy(-step / 2) }
                Key.Spacebar, Key.PageDown -> scope.launch { state.animateScrollBy(if (e.isShiftPressed) -step else step) }
                Key.PageUp -> scope.launch { state.animateScrollBy(-step) }
                Key.DirectionRight, Key.N -> next?.let { navigator.replace(screen.copy(index = it)) }
                Key.DirectionLeft, Key.P -> previous?.let { navigator.replace(screen.copy(index = it)) }
                else -> return@onKeyEvent false
            }
            true
        },
    ) {
        val list = pages
        when {
            error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.Center))
            list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            else -> LazyColumn(state = state, modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                itemsIndexed(list, key = { i, _ -> i }) { i, page ->
                    AsyncImage(
                        key = "${screen.source.id}:${chapter.name}:$i:${page.url}${page.imageUrl}",
                        load = { screen.source.pageImage(page) },
                        modifier = Modifier.widthIn(max = 900.dp).fillMaxWidth(),
                        contentScale = ContentScale.FillWidth,
                        placeholder = { Box(Modifier.height(1200.dp), contentAlignment = Alignment.Center) { Text("${i + 1}", color = Color.Gray) } },
                    )
                }
                item {
                    Row(Modifier.padding(32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        previous?.let { OutlinedButton(onClick = { navigator.replace(screen.copy(index = it)) }) { Text("Previous chapter") } }
                        next?.let { Button(onClick = { navigator.replace(screen.copy(index = it)) }) { Text("Next chapter") } }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { navigator.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
            Text("${screen.details.entry.title} · ${chapter.name}", color = Color.White, style = MaterialTheme.typography.titleSmall)
        }
    }
}
