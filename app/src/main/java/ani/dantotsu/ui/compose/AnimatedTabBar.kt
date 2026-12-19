package ani.dantotsu.ui.compose

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max

/**
 * A tab of [AnimatedTabBar]: its icon, shown while it isn't picked, and its title, shown while it
 * is; [badge] puts a count beside both ("" for a bare dot, null for none).
 */
class TabBarItem(@DrawableRes val icon: Int, val title: String, val badge: String? = null)

/** R.anim.over_shoot: OvershootInterpolator with a tension of 1.4. */
internal val OverShoot = Easing { x ->
    val t = x - 1f
    t * t * (2.4f * t + 1.4f) + 1f
}

private val AccelerateDecelerate = Easing { x -> (cos((x + 1) * PI) / 2 + 0.5).toFloat() }

private const val DURATION = 400

/** The library's own badge red, for bars that don't pick theirs. */
val TabBadgeRed = Color(255, 12, 16)

/**
 * The app's animated tab bar, as the AnimatedBottomBar library drew it: equal tabs, the picked one
 * showing its title in colorPrimary and the others their icon, the title sliding up in from below
 * as the icon slides up out of sight; a round 3dp indicator over the picked tab slides along the
 * top edge, or the bottom one [indicatorAtBottom] (the start edge for a [vertical] rail, whose
 * titles read bottom to top), inset [indicatorMargin] from the tab's sides.
 */
@Composable
fun AnimatedTabBar(
    tabs: List<TabBarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    indicatorAtBottom: Boolean = false,
    indicatorMargin: Dp = 0.dp,
    textSize: TextUnit = 14.sp,
    badgeColor: Color = TabBadgeRed,
    /** The unpicked tabs' icons; textColorPrimary by default. */
    iconColor: Color = Color.Unspecified,
    /** The picked tab's title; colorPrimary by default. */
    selectedColor: Color = Color.Unspecified,
    /** colorPrimary by default. */
    indicatorColor: Color = Color.Unspecified,
    /** The library's "round" appearance, a pill half past the edge; else its "square" bar. */
    roundIndicator: Boolean = true,
    duration: Int = DURATION,
) {
    val colors = LocalViewColors.current
    val icon = iconColor.takeOrElse { colors.textPrimary }
    val picked = selectedColor.takeOrElse { colors.primary }
    val line = indicatorColor.takeOrElse { colors.primary }
    val indicator = remember { Animatable(selected.toFloat()) }
    // A first selection (from none, -1) jumps there, as the library's did; later ones animate.
    var from by remember { mutableIntStateOf(selected) }
    val jump = from < 0
    LaunchedEffect(selected) {
        if (from < 0) indicator.snapTo(selected.toFloat())
        else indicator.animateTo(selected.toFloat(), tween(duration, easing = OverShoot))
        from = selected
    }
    val textStyle = viewText(Fonts.poppinsBold, textSize, picked)
    Box(
        modifier
            .clipToBounds()
            .drawWithContent {
                drawContent()
                if (tabs.isEmpty() || selected < 0) return@drawWithContent
                val h = 3.dp.toPx()
                val lengths = tabLengths((if (vertical) size.height else size.width).toInt(), tabs.size)
                val starts = lengths.runningFold(0) { at, l -> at + l }
                // The start slides between the tabs' own starts (past them while it overshoots);
                // the length is the picked tab's.
                val v = indicator.value
                val i = v.toInt().coerceIn(0, (tabs.size - 2).coerceAtLeast(0))
                val start = if (tabs.size == 1) 0f else starts[i] + (starts[i + 1] - starts[i]) * (v - i)
                val span = lengths[selected.coerceIn(0, tabs.lastIndex)].toFloat()
                // Round: a pill twice the height, centred on the edge so half of it shows; square:
                // a bar the height, inside the edge.
                val depth = if (roundIndicator) 2 * h else h
                val radius = CornerRadius(if (roundIndicator) h else 0f)
                if (vertical) {
                    val x = when {
                        indicatorAtBottom -> size.width - h
                        roundIndicator -> -h
                        else -> 0f
                    }
                    drawRoundRect(line, Offset(x, start), Size(depth, span), radius)
                } else {
                    // The margin is a whole number of pixels, as the library read it.
                    val margin = indicatorMargin.toPx().toInt().toFloat()
                    val y = when {
                        indicatorAtBottom -> size.height - h
                        roundIndicator -> -h
                        else -> 0f
                    }
                    drawRoundRect(line, Offset(start + margin, y), Size(span - 2 * margin, depth), radius)
                }
            },
    ) {
        @Composable
        fun Tab(index: Int) {
            val item = tabs[index]
            // 1 picked, 0 not; the title sits a tab's height below while 0, the icon a tab's
            // height above while 1.
            val shown = remember { Animatable(if (index == selected) 1f else 0f) }
            LaunchedEffect(index == selected) {
                val target = if (index == selected) 1f else 0f
                if (jump) shown.snapTo(target) else shown.animateTo(target, tween(duration, easing = OverShoot))
            }
            val badge = rememberBadge(item.badge)
            Box(
                Modifier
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
                    // The title's layout: the badge 4dp after it, both centred on each other.
                    @Composable
                    fun Title() = BasicText(
                        item.title.uppercase(),
                        style = textStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (vertical) Modifier.graphicsLayer { rotationZ = -90f } else Modifier,
                    )
                    if (vertical) {
                        Column(horizontalAlignment = ViewCenterHorizontally) {
                            Title()
                            TabBadge(badge, badgeColor, start = 4.dp)
                        }
                    } else {
                        Row(verticalAlignment = ViewCenterVertically) {
                            Title()
                            TabBadge(badge, badgeColor, start = 4.dp)
                        }
                    }
                }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationY = -size.height * shown.value
                        alpha = if (shown.value == 1f) 0f else 1f
                    },
                    contentAlignment = ViewCenterAlignment,
                ) {
                    // The icon's layout: 8dp over and under (8dp either side on a rail), the badge
                    // after the icon, pulled 8dp back up over its corner.
                    @Composable
                    fun Icon(m: Modifier) = Image(
                        painterResource(item.icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(icon),
                        modifier = m.size(24.dp),
                    )
                    val pulled = Modifier.graphicsLayer {
                        translationX = -8.dp.toPx().toInt().toFloat()
                        translationY = -8.dp.toPx().toInt().toFloat()
                    }
                    if (vertical) {
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            Icon(Modifier.align(Alignment.CenterHorizontally))
                            TabBadge(badge, badgeColor, pulled)
                        }
                    } else {
                        Row(Modifier.padding(vertical = 8.dp)) {
                            Icon(Modifier.align(ViewCenterVertically))
                            TabBadge(badge, badgeColor, pulled)
                        }
                    }
                }
            }
        }
        Layout({ tabs.indices.forEach { Tab(it) } }, Modifier.fillMaxSize()) { measurables, constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val lengths = tabLengths(if (vertical) h else w, tabs.size)
            val placeables = measurables.mapIndexed { i, m ->
                m.measure(if (vertical) Constraints.fixed(w, lengths[i]) else Constraints.fixed(lengths[i], h))
            }
            layout(w, h) {
                var at = 0
                placeables.forEachIndexed { i, p ->
                    if (vertical) p.place(0, at) else p.place(at, 0)
                    at += lengths[i]
                }
            }
        }
    }
}

/**
 * The tabs' lengths as the library's FlexboxLayoutManager gave them: every tab asks for the whole
 * bar and all shrink alike, each rounded half up with the error carried on, and the last taking
 * what's left of it (727 across two tabs: 364 and 363; across three: 242, 242 and 243).
 */
private fun tabLengths(total: Int, count: Int): List<Int> {
    if (count == 0) return emptyList()
    val share = total.toFloat() / count
    var error = 0f
    return List(count) { i ->
        var raw = share
        if (i == count - 1) {
            raw += error
            error = 0f
        }
        var length = Math.round(raw)
        error += raw - length
        if (error > 1f) {
            length += 1
            error -= 1f
        } else if (error < -1f) {
            length -= 1
            error += 1f
        }
        length
    }
}

/** A badge's text, kept while it shrinks away, and how far it has grown in. */
private class BadgeState {
    var text by mutableStateOf("")
    val fraction = Animatable(0f)
}

@Composable
private fun rememberBadge(badge: String?): BadgeState {
    val state = remember { BadgeState() }
    if (badge != null) state.text = badge
    LaunchedEffect(badge != null) {
        // The library's BadgeView: a 150ms scale, in and out, with ValueAnimator's easing.
        state.fraction.animateTo(if (badge != null) 1f else 0f, tween(150, easing = AccelerateDecelerate))
    }
    return state
}

/**
 * The library's BadgeView: a 16dp pill of bold 9sp white text, at least as wide as it is tall (a
 * 4dp dot with no text), [start] the room before it; it and its layout scale in together.
 */
@Composable
private fun TabBadge(state: BadgeState, color: Color, modifier: Modifier = Modifier, start: Dp = 0.dp) {
    val density = LocalDensity.current
    val paint = remember(density) {
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = with(density) { 9.sp.toPx() }.toInt().toFloat()
            this.color = android.graphics.Color.WHITE
        }
    }
    val bounds = remember { Rect() }
    val text = state.text
    val pad = with(density) { start.toPx() }.toInt()
    val dp = with(density) { 1.dp.toPx() }
    val fullWidth = max(paint.measureText(text).toInt() + (6 * dp).toInt(), (16 * dp).toInt()) + pad
    val fullHeight = (16 * dp).toInt()
    Canvas(
        modifier.layout { measurable, _ ->
            val f = state.fraction.value
            val w = (fullWidth * f).toInt()
            val h = (fullHeight * f).toInt()
            val p = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) { p.place(0, 0) }
        },
    ) {
        val f = state.fraction.value
        if (f <= 0f) return@Canvas
        val w = size.width.toInt()
        val h = size.height.toInt()
        val cx = (w + pad) / 2
        val cy = h / 2
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            val bg = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { this.color = color.toArgb() }
            val save = canvas.save()
            canvas.scale(f, f, cx.toFloat(), cy.toFloat())
            if (text.isEmpty()) {
                canvas.drawCircle(cx.toFloat(), cy.toFloat(), (4 * dp).toInt().toFloat(), bg)
            } else {
                val r = (8 * dp).toInt().toFloat()
                canvas.drawRoundRect(pad.toFloat(), 0f, w.toFloat(), h.toFloat(), r, r, bg)
                paint.getTextBounds(text, 0, text.length, bounds)
                val x = (w + pad) / 2f - bounds.width() / 2 - bounds.left
                val y = h / 2f + bounds.height() / 2 - bounds.bottom
                canvas.drawText(text, x, y, paint)
            }
            canvas.restoreToCount(save)
        }
    }
}
