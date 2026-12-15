package ani.dantotsu.ui.compose

import android.text.Layout as TextLayout
import android.util.TypedValue
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import ani.dantotsu.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.util.animationsEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A pager and the tab strip over it, kept in step as PagerTabsMediator kept a TabLayout and a
 * ViewPager2: a swipe drags the indicator along, a tab tap switches with the shared-axis motion
 * ([switchTo]) rather than scrolling past the pages in between.
 */
@Stable
class SharedAxisTabsState internal constructor(val pager: PagerState, private val scope: CoroutineScope) {
    /** Where the indicator is, in tabs (fractional while it moves). */
    internal val indicator = Animatable(pager.currentPage.toFloat())

    /** The whole pager's fade and drift while a tap switches pages. */
    internal val switchAlpha = Animatable(1f)
    internal val switchShift = Animatable(0f)

    /** The tab a tap is switching to, while its fade-out runs. */
    internal var switching by mutableStateOf<Int?>(null)

    /** The tab drawn as selected. */
    val selected: Int
        get() = switching ?: indicator.value.roundToInt()

    /**
     * Switches to [page] as a tab tap does: the old page fades out drifting away, the new one fades
     * in sliding into place, and the indicator slides over meanwhile.
     */
    fun switchTo(page: Int, travelPx: Float) {
        val from = switching ?: pager.currentPage
        if (page == from) return
        scope.launch { indicator.animateTo(page.toFloat(), tween(300, easing = FastOutSlowInEasing)) }
        if (!animationsEnabled) {
            scope.launch { pager.scrollToPage(page) }
            return
        }
        val direction = if (page > from) 1 else -1
        switching = page
        scope.launch {
            launch { switchAlpha.animateTo(0f, tween(120, easing = FastOutLinearInEasing)) }
            switchShift.animateTo(-direction * travelPx, tween(120, easing = FastOutLinearInEasing))
            pager.scrollToPage(page)
            switching = null
            switchShift.snapTo(direction * travelPx)
            launch { switchAlpha.animateTo(1f, tween(200, easing = LinearOutSlowInEasing)) }
            switchShift.animateTo(0f, tween(200, easing = LinearOutSlowInEasing))
        }
    }

    /** Lands on [page] at once, with no motion: opening on a tab, or the tabs being rebuilt. */
    fun jumpTo(page: Int) {
        scope.launch {
            switching = null
            switchAlpha.snapTo(1f)
            switchShift.snapTo(0f)
            pager.scrollToPage(page)
            indicator.snapTo(page.toFloat())
        }
    }
}

@Composable
fun rememberSharedAxisTabsState(pager: PagerState): SharedAxisTabsState {
    val scope = rememberCoroutineScope()
    val state = remember(pager) { SharedAxisTabsState(pager, scope) }
    // A swipe drags the indicator with it; a tap's own animation is left alone.
    LaunchedEffect(state) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction to pager.isScrollInProgress }
            .collect { (position, scrolling) ->
                if (scrolling && state.switching == null) state.indicator.snapTo(position)
                else if (!scrolling && state.switching == null && !state.indicator.isRunning) {
                    state.indicator.snapTo(pager.currentPage.toFloat())
                }
            }
    }
    return state
}

/** How a tab strip is laid out; the defaults are a scrollable Material 3 TabLayout's. */
class TabStripStyle(
    /** `app:tabContentStart`: where the first tab's content starts. */
    val contentStart: Dp = 0.dp,
    val tabPadding: Dp = 16.dp,
    val minTabWidth: Dp = 160.dp,
    val height: Dp = 48.dp,
    val labelSizeSp: Float = 14f,
    /** Label colours; null for the theme's (primary, onSurfaceVariant). */
    val selectedColor: Color? = null,
    val unselectedColor: Color? = null,
    /** The 1dp line under the strip, which a TabLayout styled without one leaves out. */
    val divider: Boolean = true,
)

/**
 * A scrollable TabLayout drawn in Compose: labels in capitals, the selected one in the primary
 * colour over a 3dp indicator as wide as its label, a 1dp divider under the strip, and the strip
 * scrolled to keep the selected tab in the middle.
 */
@Composable
fun SharedAxisTabStrip(
    state: SharedAxisTabsState,
    labels: List<String>,
    modifier: Modifier = Modifier,
    style: TabStripStyle = TabStripStyle(),
    travel: Dp = 30.dp,
    /** A tap on the tab already selected. */
    onReselect: ((Int) -> Unit)? = null,
) {
    val colors = LocalViewColors.current
    val density = LocalDensity.current
    val unselected = style.unselectedColor ?: colors.onSurfaceVariant
    val textStyle = viewText(Fonts.poppinsBold, style.labelSizeSp.sp, unselected)
    val context = LocalContext.current
    val upper = labels.map { it.uppercase(Locale.getDefault()) }
    val scroll = rememberScrollState()
    with(density) {
        // Measured as a TextView measures, which is what TabLayout sized its tabs by: Compose's
        // own text measure came out a few pixels wider per label.
        val textWidths = remember(upper, style.labelSizeSp, fontScale) {
            val paint = TextView(context).apply {
                typeface = ResourcesCompat.getFont(context, R.font.poppins_bold)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, style.labelSizeSp)
            }.paint
            upper.map { TextLayout.getDesiredWidth(it, paint) }
        }
        val widths = textWidths.map {
            maxOf(style.minTabWidth.roundToPx(), ceil(it).toInt() + 2 * style.tabPadding.roundToPx())
        }
        // TabLayout pads its strip by the content start less a tab's own padding.
        val startPad = (style.contentStart - style.tabPadding).roundToPx().coerceAtLeast(0)
        val lefts = widths.runningFold(startPad) { acc, w -> acc + w }
        val travelPx = travel.toPx()
        val divider = colors.outlineVariant
        val indicatorColor = style.selectedColor ?: colors.primary

        /** The indicator's span at a fractional tab position, eased linearly between tabs. */
        fun span(position: Float): Pair<Float, Float> {
            if (widths.isEmpty()) return 0f to 0f
            val i = floor(position).toInt().coerceIn(0, widths.lastIndex)
            val j = (i + 1).coerceAtMost(widths.lastIndex)
            val f = (position - i).coerceIn(0f, 1f)
            // TabLayout's indicator sits 2dp in from each end of its label.
            fun rect(k: Int): Pair<Float, Float> {
                val w = ceil(textWidths[k]) - 4.dp.toPx()
                val l = lefts[k] + (widths[k] - w) / 2f
                return l to l + w
            }
            val (al, ar) = rect(i)
            val (bl, br) = rect(j)
            return (al + (bl - al) * f) to (ar + (br - ar) * f)
        }

        // Keeps the selected tab centred, as TabLayout's calculateScrollXForTab.
        LaunchedEffect(widths) {
            snapshotFlow { state.indicator.value }.collect { position ->
                if (widths.isEmpty()) return@collect
                val i = floor(position).toInt().coerceIn(0, widths.lastIndex)
                val f = (position - i).coerceIn(0f, 1f)
                val next = widths.getOrElse(i + 1) { 0 }
                val x = lefts[i] + widths[i] / 2f + (widths[i] + next) * f / 2f - scroll.viewportSize / 2f
                scroll.scrollTo(x.roundToInt().coerceIn(0, scroll.maxValue))
            }
        }

        Box(
            modifier
                .fillMaxWidth()
                .height(style.height)
                .drawBehind {
                    if (!style.divider) return@drawBehind
                    val y = size.height - 1f
                    drawRect(divider, Offset(0f, y), Size(size.width, 1f))
                },
        ) {
            Layout(
                content = {
                    upper.forEachIndexed { index, label ->
                        Box(
                            Modifier
                                .semantics { contentDescription = labels[index] }
                                .clickable {
                                    if (index == state.selected) onReselect?.invoke(index)
                                    else state.switchTo(index, travelPx)
                                },
                            contentAlignment = ViewCenterAlignment,
                        ) {
                            Text(
                                label,
                                style = textStyle.copy(color = if (index == state.selected) indicatorColor else unselected),
                            )
                        }
                    }
                },
                modifier = Modifier
                    .horizontalScroll(scroll)
                    .drawBehind {
                        val (l, r) = span(state.indicator.value)
                        // 3dp high, its top corners shaved off as the Material drawable's came
                        // out: a slope over the top dp, a dp and a half long.
                        val bottom = size.height
                        val top = bottom - 3.dp.toPx()
                        val rise = 1.dp.toPx()
                        val run = 4.5f.dp.toPx().coerceAtMost((r - l) / 2)
                        drawPath(
                            Path().apply {
                                moveTo(l, bottom)
                                lineTo(l, top + rise)
                                lineTo(l + run, top)
                                lineTo(r - run, top)
                                lineTo(r, top + rise)
                                lineTo(r, bottom)
                                close()
                            },
                            indicatorColor,
                        )
                    },
            ) { measurables, constraints ->
                val height = style.height.roundToPx()
                val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i], height)) }
                layout(lefts.last(), height) {
                    placeables.forEachIndexed { i, p -> p.place(lefts[i], 0) }
                }
            }
        }
    }
}

/** Centres as Android's Gravity.CENTER does: whole pixels, rounded down. */
private val ViewCenterAlignment = androidx.compose.ui.Alignment { size, space, _ ->
    androidx.compose.ui.unit.IntOffset((space.width - size.width) / 2, (space.height - size.height) / 2)
}

/**
 * The pages, moving as useSharedAxisTransitions moved a ViewPager2's: a swipe shows one page at a
 * time, the old one gone by the halfway point and the new one drifting [travel] into place as it
 * fades in; a tab tap's switch fades the whole pager out and back.
 */
@Composable
fun SharedAxisPager(
    state: SharedAxisTabsState,
    modifier: Modifier = Modifier,
    travel: Dp = 30.dp,
    key: ((Int) -> Any)? = null,
    /** False for pages switched only from their tabs, as a ViewPager2 with user input off. */
    userScrollEnabled: Boolean = true,
    /** Pages kept composed either side; 0 when a page loads something as it first shows. */
    beyondViewportPageCount: Int = 1,
    page: @Composable (Int) -> Unit,
) {
    val travelPx = with(LocalDensity.current) { travel.toPx() }
    HorizontalPager(
        state.pager,
        modifier.graphicsLayer {
            alpha = state.switchAlpha.value
            translationX = state.switchShift.value
        },
        beyondViewportPageCount = beyondViewportPageCount,
        userScrollEnabled = userScrollEnabled,
        key = key,
    ) { index ->
        Box(
            Modifier.graphicsLayer {
                if (!animationsEnabled) return@graphicsLayer
                val offset = state.pager.getOffsetDistanceInPages(index)
                alpha = (1f - abs(offset) * 2f).coerceIn(0f, 1f)
                // Brought over the page showing only while it shows itself: Compose hit-tests
                // through the layer, so a page drawn invisibly on top would take every tap.
                if (abs(offset) < 0.5f) translationX = -offset * size.width + offset * travelPx
            },
        ) { page(index) }
    }
}
