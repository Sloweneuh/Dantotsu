package ani.dantotsu.ui.compose

import android.view.ViewConfiguration
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext

/**
 * A View's vertical fading edges (`requiresFadingEdge="vertical"`) on a lazy list: the content fades
 * out over the system's fading-edge length at an edge with more to scroll to, the fade shortening
 * as the list nears that end, the way a RecyclerView's does.
 */
fun Modifier.verticalFadingEdges(state: LazyListState): Modifier = composed {
    val length = ViewConfiguration.get(LocalContext.current).scaledFadingEdgeLength.toFloat()
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (length <= 0f) return@drawWithContent
            val info = state.layoutInfo
            val top = if (state.firstVisibleItemIndex > 0) 1f
            else (state.firstVisibleItemScrollOffset / length).coerceIn(0f, 1f)
            val last = info.visibleItemsInfo.lastOrNull()
            val bottom = when {
                last == null -> 0f
                last.index < info.totalItemsCount - 1 -> 1f
                else -> ((last.offset + last.size + info.afterContentPadding - info.viewportEndOffset) / length)
                    .coerceIn(0f, 1f)
            }
            fade(top * length, atTop = true)
            fade(bottom * length, atTop = false)
        }
}

/** [verticalFadingEdges] for a lazy grid, its rows' ends standing for a list's items'. */
fun Modifier.verticalFadingEdges(state: LazyGridState): Modifier = composed {
    val length = ViewConfiguration.get(LocalContext.current).scaledFadingEdgeLength.toFloat()
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (length <= 0f) return@drawWithContent
            val info = state.layoutInfo
            val top = if (state.firstVisibleItemIndex > 0 && info.visibleItemsInfo.firstOrNull()?.row != 0) 1f
            else (state.firstVisibleItemScrollOffset / length).coerceIn(0f, 1f)
            val last = info.visibleItemsInfo.maxByOrNull { it.offset.y + it.size.height }
            val bottom = when {
                last == null -> 0f
                info.visibleItemsInfo.last().index < info.totalItemsCount - 1 -> 1f
                else -> ((last.offset.y + last.size.height + info.afterContentPadding - info.viewportEndOffset) / length)
                    .coerceIn(0f, 1f)
            }
            fade(top * length, atTop = true)
            fade(bottom * length, atTop = false)
        }
}

/** [verticalFadingEdges] across a horizontal lazy list (`requiresFadingEdge="horizontal"`). */
fun Modifier.horizontalFadingEdges(state: LazyListState): Modifier = composed {
    val length = ViewConfiguration.get(LocalContext.current).scaledFadingEdgeLength.toFloat()
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (length <= 0f) return@drawWithContent
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            val start = when {
                first == null -> 0f
                first.index > 0 -> 1f
                else -> ((info.viewportStartOffset + info.beforeContentPadding - first.offset) / length).coerceIn(0f, 1f)
            }
            val last = info.visibleItemsInfo.lastOrNull()
            val end = when {
                last == null -> 0f
                last.index < info.totalItemsCount - 1 -> 1f
                else -> ((last.offset + last.size + info.afterContentPadding - info.viewportEndOffset) / length)
                    .coerceIn(0f, 1f)
            }
            sideFade(start * length, atStart = true)
            sideFade(end * length, atStart = false)
        }
}

private fun ContentDrawScope.sideFade(width: Float, atStart: Boolean) {
    if (width <= 0f) return
    val edge = if (atStart) 0f else size.width
    val inner = if (atStart) width else size.width - width
    drawRect(
        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = edge, endX = inner),
        topLeft = androidx.compose.ui.geometry.Offset(minOf(edge, inner), 0f),
        size = androidx.compose.ui.geometry.Size(width, size.height),
        blendMode = BlendMode.DstOut,
    )
}

private fun ContentDrawScope.fade(height: Float, atTop: Boolean) {
    if (height <= 0f) return
    val edge = if (atTop) 0f else size.height
    val inner = if (atTop) height else size.height - height
    drawRect(
        Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = edge, endY = inner),
        topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(edge, inner)),
        size = androidx.compose.ui.geometry.Size(size.width, height),
        blendMode = BlendMode.DstOut,
    )
}
