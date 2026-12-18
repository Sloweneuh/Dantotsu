package ani.dantotsu.ui.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.toBitmap
import ani.dantotsu.R
import ani.dantotsu.util.animationsEnabled
import kotlin.math.floor
import kotlin.math.sin

/**
 * [ani.dantotsu.others.PatternBackgroundView] in Compose: [icon] tiled in a staggered grid that
 * drifts diagonally, each copy turning gently with its own phase, in the accent at low opacity.
 * Still when the app's animations are off; ~30 frames a second otherwise, and none while the
 * window is stopped (the frame clock pauses).
 */
@Composable
fun PatternBackground(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
    spacing: Dp = 76.dp,
    opacity: Float = 0.08f,
    speed: Dp = 10.dp,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val primary = LocalViewColors.current.primary.toArgb()
    val sizePx = with(density) { iconSize.roundToPx() }
    val tile = remember(icon, sizePx, primary) {
        ContextCompat.getDrawable(context, icon)?.mutate()?.let {
            DrawableCompat.setTint(it, primary)
            it.toBitmap(sizePx, sizePx).asImageBitmap()
        }
    } ?: return
    var seconds by remember { mutableFloatStateOf(0f) }
    if (animationsEnabled) LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        var last = start
        while (true) {
            withFrameMillis { now ->
                if (now - last >= FRAME_MS) {
                    last = now
                    seconds = (now - start) / 1000f
                }
            }
        }
    }
    val spacingPx = with(density) { spacing.toPx() }
    val speedPx = with(density) { speed.toPx() }
    val alpha = (opacity * 255).toInt() / 255f
    Canvas(modifier.clearAndSetSemantics {}) {
        val t = seconds
        // The staggered grid repeats every cell across and every two cells down, so the drift is
        // wrapped to that period and the grid stays seamless. Whole cells wrapped away are
        // counted, so each icon keeps its own rotation phase as it travels.
        val travel = t * speedPx
        val offX = travel % spacingPx
        val offY = travel % (spacingPx * 2)
        val wrappedCols = floor(travel / spacingPx).toInt()
        val wrappedRows = floor(travel / (spacingPx * 2)).toInt() * 2
        val half = sizePx / 2f
        val rows = (size.height / spacingPx).toInt() + 2
        val cols = (size.width / spacingPx).toInt() + 2
        for (r in -2..rows) {
            // Every other row sits half a cell over: a staggered grid reads less mechanical.
            val stagger = if (Math.floorMod(r, 2) == 0) 0f else spacingPx / 2
            val py = r * spacingPx + offY - half
            for (c in -2..cols) {
                val px = c * spacingPx + stagger + offX - half
                val angle = if (animationsEnabled) {
                    sin(t * 0.6f + (r - wrappedRows) * 0.9f + (c - wrappedCols) * 1.3f) * 18f
                } else 0f
                rotate(angle, Offset(px + half, py + half)) {
                    drawImage(tile, Offset(px, py), alpha = alpha)
                }
            }
        }
    }
}

private const val FRAME_MS = 32L

/** A list screen's empty message, its icon drifting behind it (list_empty_state.xml as was). */
@Composable
fun ListEmptyState(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int = R.drawable.ic_round_edit_note_24) {
    val colors = LocalViewColors.current
    Box(modifier) {
        PatternBackground(icon, Modifier.matchParentSize())
        Column(
            Modifier.align(ViewCenterAlignment).alpha(0.6f).padding(24.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            Image(
                painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onBackground),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text,
                style = viewText(Fonts.poppinsSemiBold, 16.sp, colors.textPrimary).copy(textAlign = TextAlign.Center),
            )
        }
    }
}

/**
 * A message over a drifting [icon], the text centred in the whole space: the notification and feed
 * tabs' empty state (notification_empty_state.xml as was) by default; [font], [size], [alpha]
 * and [margin] fit it to others (History's).
 */
@Composable
fun PatternMessage(
    text: String,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    font: FontFamily = Fonts.poppinsSemiBold,
    size: TextUnit = 14.sp,
    alpha: Float = 1f,
    margin: Dp = 0.dp,
) {
    Box(modifier, contentAlignment = ViewCenterAlignment) {
        PatternBackground(icon, Modifier.matchParentSize())
        Text(
            text,
            style = viewText(font, size, LocalViewColors.current.textPrimary).copy(textAlign = TextAlign.Center),
            modifier = Modifier.fillMaxWidth().padding(horizontal = margin).alpha(alpha),
        )
    }
}

/** The settings search's empty state: the message under its icon, the icon drifting behind. */
@Composable
fun SearchEmptyState(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int = R.drawable.ic_round_search_off_24) {
    val colors = LocalViewColors.current
    Box(modifier, contentAlignment = ViewCenterAlignment) {
        PatternBackground(icon, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxWidth().alpha(0.58f).padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            Image(
                painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onBackground),
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text,
                style = viewText(Fonts.poppinsSemiBold, 14.sp, colors.textPrimary).copy(textAlign = TextAlign.Center),
            )
        }
    }
}

/**
 * A search or browse with nothing to show (layout_search_empty_state.xml's look): [icon] over
 * [text], centred, the icon drifting behind.
 */
@Composable
fun ResultsEmptyState(text: String, @DrawableRes icon: Int, modifier: Modifier = Modifier) {
    val colors = LocalViewColors.current
    Box(modifier) {
        PatternBackground(icon, Modifier.matchParentSize())
        Column(
            Modifier.align(ViewCenterAlignment).padding(24.dp),
            horizontalAlignment = ViewCenterHorizontally,
        ) {
            Image(
                painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.onBackground),
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text,
                style = viewText(Fonts.poppins, 14.sp, colors.onBackground).copy(textAlign = TextAlign.Center),
            )
        }
    }
}
