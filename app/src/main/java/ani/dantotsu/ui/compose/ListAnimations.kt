package ani.dantotsu.ui.compose

import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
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

private const val FADE_MS = 120
private const val MOVE_MS = 250
