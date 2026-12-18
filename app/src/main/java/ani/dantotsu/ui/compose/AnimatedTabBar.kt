package ani.dantotsu.ui.compose

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A tab of [AnimatedTabBar]: its icon, shown while it isn't picked, and its title, shown while it is. */
class TabBarItem(@DrawableRes val icon: Int, val title: String)

/** R.anim.over_shoot: OvershootInterpolator with a tension of 1.4. */
internal val OverShoot = Easing { x ->
    val t = x - 1f
    t * t * (2.4f * t + 1.4f) + 1f
}

private const val DURATION = 400

/**
 * The app's animated tab bar, as the AnimatedBottomBar library drew it: equal tabs, the picked one
 * showing its title in colorPrimary and the others their icon, the title sliding up in from below
 * as the icon slides up out of sight; a round 3dp indicator over the picked tab slides along the
 * top edge (the start edge for a [vertical] rail, whose titles read bottom to top).
 */
@Composable
fun AnimatedTabBar(
    tabs: List<TabBarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val colors = LocalViewColors.current
    val indicator = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected) {
        indicator.animateTo(selected.toFloat(), tween(DURATION, easing = OverShoot))
    }
    val textStyle = viewText(Fonts.poppinsBold, 14.sp, colors.primary)
    Box(
        modifier
            .clipToBounds()
            .drawWithContent {
                drawContent()
                val h = 3.dp.toPx()
                // A tab wide, and the last tab's odd pixels wider over that one.
                val length = (if (vertical) size.height else size.width).toInt()
                val tab = length / tabs.size
                val last = length - tabs.lastIndex * tab
                val span = if (indicator.value >= tabs.lastIndex) last.toFloat() else tab.toFloat()
                val start = indicator.value * tab
                if (vertical) {
                    drawRoundRect(colors.primary, Offset(-h, start), Size(2 * h, span), CornerRadius(h))
                } else {
                    drawRoundRect(colors.primary, Offset(start, -h), Size(span, 2 * h), CornerRadius(h))
                }
            },
    ) {
        @Composable
        fun Tab(index: Int, tabModifier: Modifier) {
            val item = tabs[index]
            // 1 picked, 0 not; the title sits a tab's height below while 0, the icon a tab's
            // height above while 1.
            val shown = remember { Animatable(if (index == selected) 1f else 0f) }
            LaunchedEffect(index == selected) {
                shown.animateTo(if (index == selected) 1f else 0f, tween(DURATION, easing = OverShoot))
            }
            Box(
                tabModifier
                    .clipToBounds()
                    .selectable(
                        selected = index == selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                    ) { if (index != selected) onSelect(index) },
                contentAlignment = ViewCenterAlignment,
            ) {
                // Each fills the tab, so a layer's height is the tab's: what the library slid by.
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationY = size.height * (1f - shown.value)
                        alpha = if (shown.value == 0f) 0f else 1f
                    },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    BasicText(
                        item.title.uppercase(),
                        style = textStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (vertical) Modifier.graphicsLayer { rotationZ = -90f } else Modifier,
                    )
                }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationY = -size.height * shown.value
                        alpha = if (shown.value == 1f) 0f else 1f
                    },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    Image(
                        painterResource(item.icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.textPrimary),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        // The library's tabs: each the bar's length over their count, rounded down, end to end
        // from the start, the last one taking whatever is left over.
        Layout({ tabs.indices.forEach { Tab(it, Modifier) } }, Modifier.fillMaxSize()) { measurables, constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val tab = (if (vertical) h else w) / tabs.size
            val placeables = measurables.mapIndexed { i, m ->
                val length = if (i == tabs.lastIndex) (if (vertical) h else w) - i * tab else tab
                m.measure(if (vertical) Constraints.fixed(w, length) else Constraints.fixed(length, h))
            }
            layout(w, h) {
                placeables.forEachIndexed { i, p -> if (vertical) p.place(0, i * tab) else p.place(i * tab, 0) }
            }
        }
    }
}
