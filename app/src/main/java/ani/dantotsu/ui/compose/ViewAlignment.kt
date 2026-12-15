package ani.dantotsu.ui.compose

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset

/**
 * Centres as a FrameLayout's `layout_gravity="center"` does: the odd pixel left over goes below and
 * to the right, where Compose's own [Alignment.Center] rounds it the other way.
 */
val ViewCenterAlignment = Alignment { size, space, _ ->
    IntOffset((space.width - size.width) / 2, (space.height - size.height) / 2)
}
