package ani.dantotsu.settings

import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.viewText

/**
 * One row of a tiled settings list in Compose: a page to open (a title, a line under it, an icon),
 * or a small capitalised header above a group of them.
 *
 * @param onClick gets the row's icon view, which a page transition flies into the page it opens.
 */
data class SettingsTile(
    val key: String,
    val title: String,
    val desc: String = "",
    @DrawableRes val icon: Int = 0,
    val header: Boolean = false,
    /** Begins a new group of tiles, set apart from the ones above it. */
    val startsGroup: Boolean = false,
    val enabled: Boolean = true,
    val onClick: (icon: View) -> Unit = {},
    val onLongClick: (() -> Unit)? = null,
)

internal val TileGap = 2.dp
internal val TileGroupGap = 16.dp
internal val TileColumnGap = 12.dp
internal val TileOuterRadius = 24.dp
internal val TileInnerRadius = 6.dp

/**
 * The tiled settings list SettingsAdapter(tiled = true) draws, in Compose: rows grouped into blocks
 * with round outer corners and tight inner ones. Past one column (a wide window), each tile stands
 * alone, round on every corner.
 */
@Composable
fun SettingsTiles(rows: List<SettingsTile>, columns: Int = 1, modifier: Modifier = Modifier) {
    val popIn = remember { PrefManager.getVal<Boolean>(PrefName.LayoutAnimations) }
    Column(modifier) {
        if (columns > 1) {
            rows.chunked(columns).forEachIndexed { line, chunk ->
                if (line > 0) Spacer(Modifier.height(TileColumnGap))
                Row(horizontalArrangement = Arrangement.spacedBy(TileColumnGap), verticalAlignment = Alignment.Top) {
                    chunk.forEach { row ->
                        key(row.key) { Tile(row, groupStart = true, groupEnd = true, popIn, Modifier.weight(1f)) }
                    }
                    repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            return@Column
        }
        rows.forEachIndexed { i, row ->
            val prev = rows.getOrNull(i - 1)
            val next = rows.getOrNull(i + 1)
            val breakBefore = prev == null || prev.header || row.startsGroup
            Spacer(
                Modifier.height(
                    when {
                        prev == null -> 0.dp
                        // A header sits just above its own group, and well clear of the one before it.
                        row.header -> TileGroupGap + 8.dp
                        prev.header -> 8.dp
                        breakBefore -> TileGroupGap
                        else -> TileGap
                    },
                ),
            )
            key(row.key) {
                if (row.header) Header(row.title)
                else Tile(
                    row,
                    groupStart = breakBefore,
                    groupEnd = next == null || next.header || next.startsGroup,
                    popIn = popIn,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    val colors = LocalViewColors.current
    Text(
        text.uppercase(),
        style = viewText(Fonts.poppinsBold, 11.sp, colors.primary, letterSpacing = (11 * 0.08).sp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 2.dp),
    )
}

/** View animation's overshoot (res/anim/over_shoot.xml: tension 1.4). */
private val Overshoot = OvershootInterpolator(1.4f).let { Easing { x -> it.getInterpolation(x) } }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(row: SettingsTile, groupStart: Boolean, groupEnd: Boolean, popIn: Boolean, modifier: Modifier) {
    val colors = LocalViewColors.current
    val top = if (groupStart) TileOuterRadius else TileInnerRadius
    val bottom = if (groupEnd) TileOuterRadius else TileInnerRadius
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    // Rows scale in as they appear, as setAnimation does to a bound row.
    val scale = remember { Animatable(if (popIn) 0f else 1f) }
    if (popIn) {
        LaunchedEffect(Unit) {
            val speed = PrefManager.getVal<Float>(PrefName.AnimationSpeed)
            scale.animateTo(1f, tween((150 * speed).toInt(), easing = Overshoot))
        }
    }
    val iconView = remember { arrayOfNulls<View>(1) }
    val interaction = remember { MutableInteractionSource() }
    val minText: Dp = with(LocalDensity.current) { 44.sp.toDp() }

    Row(
        modifier
            .scale(scale.value)
            .alpha(if (row.enabled) 1f else 0.5f)
            .clip(shape)
            .background(colors.tile)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = { if (row.enabled) iconView[0]?.let(row.onClick) },
                onLongClick = row.onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A real ImageView: the page transition carries this view into the opened page's header.
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    imageTintList = android.content.res.ColorStateList.valueOf(colors.primary.toArgb())
                }.also { iconView[0] = it }
            },
            update = { view ->
                view.setImageDrawable(ContextCompat.getDrawable(view.context, row.icon))
                iconView[0] = view
            },
            modifier = Modifier.padding(vertical = 16.dp).padding(end = 24.dp).size(24.dp),
        )
        Column(Modifier.weight(1f).heightIn(min = minText)) {
            Text(row.title, style = viewText(Fonts.poppinsBold, 16.sp, colors.onSurface))
            Box(Modifier.alpha(0.66f).padding(end = 28.dp)) {
                Text(row.desc, style = viewText(Fonts.poppinsSemiBold, 14.sp, colors.onSurfaceVariant))
            }
        }
    }
}
