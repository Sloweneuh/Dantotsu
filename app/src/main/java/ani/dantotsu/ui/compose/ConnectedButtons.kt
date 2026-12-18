package ani.dantotsu.ui.compose

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * A text segment of a connected button group, as ChoiceToggleButton drew one: the chosen segment
 * a pill on a wash of the accent, the rest on a faint neutral fill, rounded fully only at the
 * group's ends ([first], [last]); inner corners tighten while pressed. Put the segments in a Row
 * 2dp apart.
 */
@Composable
fun ConnectedSegment(
    text: String,
    chosen: Boolean,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    size: TextUnit = 12.sp,
    onClick: () -> Unit,
) {
    val colors = LocalViewColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val inner by animateDpAsState(if (pressed) 4.dp else 8.dp, label = "inner")
    val shape = if (chosen) CircleShape else {
        val full = CornerSize(50)
        val small = CornerSize(inner)
        val start = if (first) full else small
        val end = if (last) full else small
        RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
    }
    val fill = when {
        chosen && hovered -> colors.primary.copy(alpha = 84 / 255f)
        chosen -> colors.primary.copy(alpha = 56 / 255f)
        hovered -> colors.onSurface.copy(alpha = 34 / 255f)
        else -> colors.onSurface.copy(alpha = 18 / 255f)
    }
    val tint = if (chosen) colors.primary else colors.onSurfaceVariant.copy(alpha = 190 / 255f)
    Box(
        modifier
            .height(height)
            .clip(shape)
            .background(fill)
            .clickable(
                interaction,
                indication = ripple(color = colors.primary.copy(alpha = 60 / 255f)),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { selected = chosen },
        // The button centres its text by gravity.
        contentAlignment = ViewTextCenterAlignment,
    ) {
        Text(
            text,
            style = viewText(Fonts.poppins, size, tint, letterSpacing = 0.00714286.em),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
