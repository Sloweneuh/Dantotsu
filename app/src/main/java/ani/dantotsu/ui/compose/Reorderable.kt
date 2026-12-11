package ani.dantotsu.ui.compose

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A [androidx.compose.foundation.lazy.LazyColumn] whose rows are dragged into a new order after a
 * long press, as RecyclerView's ItemTouchHelper did: the row follows the finger, the others step
 * aside as it passes their middle, and the list scrolls when it's held near an edge.
 *
 * Put [Modifier.reorderable] on the list and [LazyItemScope.reorderableItem] on each row.
 */
class ReorderState internal constructor(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onDrop: () -> Unit,
) {
    /** The row being dragged, by key; null while none is. */
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    /** How far the dragged row is drawn from the slot it currently holds. */
    internal var offset by mutableFloatStateOf(0f)
        private set

    private var autoScroll: Job? = null

    private fun dragged(): LazyListItemInfo? =
        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }

    internal fun start(y: Float) {
        val item = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { y.toInt() in it.offset until it.offset + it.size } ?: return
        draggingKey = item.key
        offset = 0f
    }

    internal fun drag(dy: Float) {
        if (draggingKey == null) return
        offset += dy
        swapIfPassed()
        if (autoScroll?.isActive != true) autoScroll = scope.launch { scrollWhileAtEdge() }
    }

    internal fun end() {
        if (draggingKey == null) return
        autoScroll?.cancel()
        draggingKey = null
        offset = 0f
        onDrop()
    }

    /** Swaps the dragged row with the neighbour whose middle it has passed. */
    private fun swapIfPassed() {
        val current = dragged() ?: return
        val top = current.offset + offset
        val bottom = top + current.size
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != current.key && when {
                it.index > current.index -> bottom > it.offset + it.size / 2f
                else -> top < it.offset + it.size / 2f
            } && kotlin.math.abs(it.index - current.index) == 1
        } ?: return
        // Moving the first visible row would otherwise drag the scroll position along with it.
        val first = listState.firstVisibleItemIndex
        val firstOffset = listState.firstVisibleItemScrollOffset
        if (current.index == first || target.index == first) {
            scope.launch { listState.scrollToItem(first, firstOffset) }
        }
        val newSlot = if (target.index > current.index) target.offset + target.size - current.size else target.offset
        offset -= newSlot - current.offset
        onMove(current.index, target.index)
    }

    /** Scrolls a little every frame while the dragged row is held over an edge of the list. */
    private suspend fun scrollWhileAtEdge() {
        while (draggingKey != null) {
            val current = dragged() ?: return
            val info = listState.layoutInfo
            val top = current.offset + offset
            val bottom = top + current.size
            val over = when {
                top < info.viewportStartOffset -> top - info.viewportStartOffset
                bottom > info.viewportEndOffset -> bottom - info.viewportEndOffset
                else -> return
            }
            val step = (over * 0.2f).coerceIn(-24f, 24f)
            withFrameNanos { }
            val scrolled = listState.scrollBy(step)
            if (scrolled == 0f) return
            offset += scrolled
            swapIfPassed()
        }
    }
}

@Composable
fun rememberReorderState(
    onMove: (from: Int, to: Int) -> Unit,
    onDrop: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
): ReorderState {
    val scope = rememberCoroutineScope()
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    return remember(listState) { ReorderState(listState, scope, { a, b -> move(a, b) }, { drop() }) }
}

/** The list's long-press-and-drag handling. */
fun Modifier.reorderable(state: ReorderState): Modifier = pointerInput(state) {
    detectDragGesturesAfterLongPress(
        onDragStart = { state.start(it.y) },
        onDrag = { change, amount ->
            change.consume()
            state.drag(amount.y)
        },
        onDragEnd = { state.end() },
        onDragCancel = { state.end() },
    )
}

/** A row of a reorderable list: drawn over the others and under the finger while dragged. */
@Composable
fun LazyItemScope.reorderableItem(state: ReorderState, key: Any): Modifier {
    val dragging = state.draggingKey == key
    return if (dragging) {
        Modifier.zIndex(1f).graphicsLayer { translationY = state.offset }
    } else {
        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
    }
}
