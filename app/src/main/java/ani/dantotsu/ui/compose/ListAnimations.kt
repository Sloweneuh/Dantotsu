package ani.dantotsu.ui.compose

import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Modifier

/**
 * A LazyColumn row animated as RecyclerView's DefaultItemAnimator did: a row going fades out
 * (120ms), then the rows after it move into place (250ms); a row coming fades in (120ms).
 *
 * @param waitForRemovals false where rows move without any leaving (dragging to reorder), so the
 *   others step aside at once rather than after a removal's fade that isn't happening.
 */
fun LazyItemScope.viewItemAnimation(waitForRemovals: Boolean = true): Modifier = Modifier.animateItem(
    fadeInSpec = tween(FADE_MS),
    placementSpec = tween(MOVE_MS, delayMillis = if (waitForRemovals) FADE_MS else 0),
    fadeOutSpec = tween(FADE_MS),
)

/** [viewItemAnimation] for a lazy grid's cells. */
fun LazyGridItemScope.viewItemAnimation(waitForRemovals: Boolean = true): Modifier = Modifier.animateItem(
    fadeInSpec = tween(FADE_MS),
    placementSpec = tween(MOVE_MS, delayMillis = if (waitForRemovals) FADE_MS else 0),
    fadeOutSpec = tween(FADE_MS),
)

private const val FADE_MS = 120
private const val MOVE_MS = 250

/**
 * [count] columns as GridLayoutManager sizes them: the pixels left over after an even split go to
 * columns spread across the row (its calculateItemBorders), where [GridCells.Fixed] gives them all
 * to the first ones, shifting the columns between by a pixel.
 */
class ViewGridCells(private val count: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val perSpan = availableSize / count
        val remainder = availableSize % count
        var additional = 0
        return List(count) {
            var size = perSpan
            additional += remainder
            if (additional > 0 && count - additional < remainder) {
                size += 1
                additional -= count
            }
            size
        }
    }

    override fun equals(other: Any?) = other is ViewGridCells && other.count == count
    override fun hashCode() = count
}
