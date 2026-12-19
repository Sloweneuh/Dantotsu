package ani.dantotsu.settings

import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import ani.dantotsu.R
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.databinding.LayoutSearchEmptyStateBinding
import ani.dantotsu.media.MediaPanes
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.hideEmptyState

/**
 * What every tab of the extensions screen sits in: 16dp in from the sides, held to 840dp in a wide
 * window, with the empty state over the list while [empty] says so ([showEmpty] fills it in).
 */
@Composable
internal fun ExtensionsTab(
    empty: Boolean,
    showEmpty: (LayoutSearchEmptyStateBinding) -> Unit,
    list: @Composable BoxScope.(Modifier) -> Unit,
) {
    val capped = if (MediaPanes.isTwoPane(LocalConfiguration.current)) Modifier.widthIn(max = 840.dp) else Modifier
    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.TopCenter) {
        list(capped.fillMaxSize())
        if (empty) AndroidView(
            factory = {
                FrameLayout(it).also { frame -> LayoutSearchEmptyStateBinding.inflate(LayoutInflater.from(it), frame, true) }
            },
            update = { frame -> showEmpty(LayoutSearchEmptyStateBinding.bind(frame.getChildAt(0))) },
            onReset = { LayoutSearchEmptyStateBinding.bind(it.getChildAt(0)).hideEmptyState() },
            modifier = capped.fillMaxSize(),
        )
    }
}

/** An extension's icon: a View, since it's a package's drawable or a picture from the web. */
@Composable
internal fun ExtensionIcon(endMargin: Dp, bind: (ImageView) -> Unit) {
    AndroidView(
        factory = { ImageView(it) },
        update = bind,
        modifier = Modifier.padding(end = endMargin).size(40.dp),
    )
}

/** An extension's name over its version line, taking the row's free width. */
@Composable
internal fun RowScope.ExtensionTexts(name: String, version: String, versionColor: Color? = null) {
    val colors = LocalViewColors.current
    Column(Modifier.weight(1f)) {
        ExtensionTextLines(name, version, versionColor ?: colors.textPrimary)
    }
}

@Composable
private fun ColumnScope.ExtensionTextLines(name: String, version: String, versionColor: Color) {
    Text(name, style = viewText(Fonts.poppinsSemiBold, 15.sp, LocalViewColors.current.textPrimary))
    Text(version, style = viewText(Fonts.poppinsSemiBold, 10.sp, versionColor))
}

/**
 * A row as the old item_extension layout drew it: the drag mark, the icon (none when [icon] is null), name and
 * version (red when [warning]), then [buttons].
 */
@Composable
internal fun ExtensionRow(
    modifier: Modifier,
    onClick: () -> Unit,
    name: String,
    version: String,
    warning: Boolean,
    icon: ((ImageView) -> Unit)?,
    buttons: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = ViewCenter,
    ) {
        Image(
            painterResource(R.drawable.ic_round_equal_24),
            contentDescription = null,
            modifier = Modifier.startMargin((-10).dp).padding(end = 3.dp).size(40.dp, 24.dp),
        )
        if (icon != null) ExtensionIcon(endMargin = 9.dp, bind = icon)
        ExtensionTexts(name, version, if (warning) colorResource(R.color.warning) else null)
        buttons()
    }
}

/** One of a row's icon buttons: dimmed and off unless [enabled]; turning while [spinning]. */
@Composable
internal fun ExtensionRowButton(icon: Int, spinning: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val angle = if (spinning) {
        // As res/anim/rotate_indefinite: a turn backwards every 700ms.
        rememberInfiniteTransition(label = "spin").animateFloat(
            0f, -360f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Restart), label = "spin",
        ).value
    } else 0f
    Image(
        painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
        modifier = Modifier
            .padding(end = 10.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .rotate(angle)
            .clickable(enabled = enabled, indication = null, interactionSource = null, onClick = onClick),
    )
}

/** A start margin, which (unlike padding) may be negative and pull the view and those after it in. */
private fun Modifier.startMargin(margin: Dp) = layout { measurable, constraints ->
    val m = margin.roundToPx()
    val placeable = measurable.measure(constraints)
    layout((placeable.width + m).coerceAtLeast(0), placeable.height) { placeable.place(m, 0) }
}

/**
 * A header's ImageButton: 48dp, the 24dp icon in the middle tinted ?colorOnBackground, with
 * ?selectableItemBackground's ripple, or ?selectableItemBackgroundBorderless's when not [bounded].
 */
@Composable
internal fun HeaderIcon(
    icon: Int,
    description: String,
    enabled: Boolean = true,
    bounded: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = bounded, color = LocalViewColors.current.controlHighlight),
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(LocalViewColors.current.onBackground),
        )
    }
}
