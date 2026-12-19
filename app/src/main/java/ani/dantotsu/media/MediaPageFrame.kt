package ani.dantotsu.media

import androidx.annotation.DrawableRes
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import ani.dantotsu.copyToClipboard
import ani.dantotsu.ui.compose.Fonts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.ui.compose.PatternBackground
import ani.dantotsu.navBarHeight
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The frame of the standalone media pages (extension, Comick, Kitsu, Simkl, MAL, MangaBaka): a
 * header — banner, gradient, the page's own text beside the cover — that scrolls away as a page
 * scrolls up and settles open or shut like AppBarLayout's `scroll|snap`, and under it an Info
 * page and an optional list page, slid between by the bottom bar or side by side in a wide window.
 *
 * What the pages show are Views ([banner], [info], [list], [loading]), taken from wherever the
 * layout parked them. The cover card stays a View over the frame, so it can fly to and from the
 * list as the shared element: the frame moves it with the header.
 */
class MediaPageFrame(
    private val headerHeight: Dp,
    private val gradientAlpha: Float,
    private val cover: View,
    banner: View,
    info: View,
    list: View? = null,
    loading: View? = null,
    /** Whether the page has a bottom bar (72dp over the system navigation) the pages stop above. */
    private val hasBar: Boolean = list != null,
    /** The "back to the top" button's distance above the pages' bottom, before the navigation bar's. */
    private val scrollTopMargin: Dp = 16.dp,
) {
    /** Whether the list page is offered; a page that has one may still go without. */
    var hasListTab by mutableStateOf(list != null)
    /** The page the bar has selected: 0 for Info, 1 for the list. */
    var tab by mutableIntStateOf(0)

    /** The pattern drawn behind the whole list page while its empty message shows, or null. */
    private var listPattern by mutableStateOf<Int?>(null)

    /**
     * Draws [icon]'s pattern behind the whole list page whenever [empty] (its "no chapters" or "no
     * episodes" message) is visible: a pattern of the message's own would only fill the message's
     * height, the page being a scrolling column.
     */
    fun patternWhileShown(empty: View, @DrawableRes icon: Int) {
        val update = { listPattern = if (empty.visibility == View.VISIBLE) icon else null }
        empty.viewTreeObserver.addOnGlobalLayoutListener { update() }
        update()
    }
    /** Whether the pages show yet; before, only [loading] does. */
    var revealed by mutableStateOf(true)
    /** Room left under the Info page's content, in pixels, for a sheet peeking over it. */
    var infoBottomPadding by mutableIntStateOf(0)
    /**
     * Pixels the header reaches up under the status bar: added to its height, and left on screen
     * once it has scrolled away (AppBarLayout's `exitUntilCollapsed` over that minimum height).
     */
    var headerInset by mutableIntStateOf(0)
    /** The system navigation bar's height, when the page tracks it itself; else [navBarHeight]. */
    var navInset by mutableStateOf<Int?>(null)
    val infoScroll = ScrollState(0)
    val listScroll = ScrollState(0)
    /** How far the header has scrolled up, in pixels: 0 down to minus its height. */
    private val headerOffset = mutableFloatStateOf(0f)

    private val bannerLeaf = leaf(banner, ViewGroup.LayoutParams.MATCH_PARENT)
    private val infoLeaf = leaf(info, ViewGroup.LayoutParams.WRAP_CONTENT)
    private val listLeaf = list?.let { leaf(it, ViewGroup.LayoutParams.WRAP_CONTENT) }
    private val loadingLeaf = loading?.let { leaf(it, ViewGroup.LayoutParams.WRAP_CONTENT) }

    /** Whether a wide window shows the two pages side by side (and the bar has nothing to do). */
    val twoPane: Boolean
        get() = hasListTab && MediaPanes.isTwoPane(cover.resources.configuration)

    /** The composition's scope, for animations wanting its frame clock. */
    private var scope: CoroutineScope? = null

    /** Scrolls the list page back to its top, as NestedScrollView.smoothScrollTo(0, 0). */
    fun scrollListToTop() {
        scope?.launch { listScroll.animateScrollTo(0) }
    }

    /** Brings the header back down at once, as AppBarLayout.setExpanded(true, false). */
    fun expandHeader() {
        headerOffset.floatValue = 0f
    }

    private fun leaf(view: View, height: Int) = FrameLayout(view.context).apply {
        (view.parent as? ViewGroup)?.removeView(view)
        addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
    }

    /** The header's title and score, for the pages showing those two beside the cover. */
    var title by mutableStateOf("")
    var score by mutableStateOf("")

    /** Draws the frame in [view] with the [title] and [score] beside the cover. */
    fun setTitleAndScore(view: ComposeView) = setContent(view) { TitleAndScore() }

    @Composable
    private fun TitleAndScore() {
        val title = title
        Text(
            title,
            Modifier.fillMaxWidth().pointerInput(title) {
                detectTapGestures(onLongPress = { copyToClipboard(title) })
            },
            style = headerTextStyle(Fonts.poppinsBold, 18.sp, 8f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            score,
            Modifier.padding(top = 4.dp),
            style = headerTextStyle(Fonts.poppinsSemiBold, 15.sp, 8f, LocalViewColors.current.primary),
        )
    }

    /** Draws the frame in [view], with [text] in the column beside the cover. */
    fun setContent(view: ComposeView, text: @Composable ColumnScope.() -> Unit) {
        view.setContent { ViewTheme { Frame(text) } }
    }

    @Composable
    private fun Frame(text: @Composable ColumnScope.() -> Unit) {
        val density = LocalDensity.current
        scope = rememberCoroutineScope()
        val range = with(density) { headerHeight.roundToPx() }.toFloat()
        val inset = headerInset
        val nav = navInset ?: navBarHeight
        var offset by headerOffset

        // AppBarLayout's snap: once a scroll lets go part way, the header settles on whichever
        // end is nearer, faster the less of it is left to go.
        suspend fun snap() {
            val from = offset
            if (from == 0f || from == -range) return
            val to = if (from < -range / 2) -range else 0f
            val duration = ((1f + abs(to - from) / range) * 150).toInt()
            animate(from, to, animationSpec = tween(duration, easing = { 1f - (1f - it) * (1f - it) })) { value, _ ->
                offset = value
            }
        }

        // Scrolling up takes the header away before the page moves; scrolling down brings it
        // back once the page is at its top.
        val connection = remember(range) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceAtLeast(-range)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f) return Offset.Zero
                    val next = (offset + available.y).coerceAtMost(0f)
                    val used = next - offset
                    offset = next
                    return Offset(0f, used)
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    snap()
                    return Velocity.Zero
                }
            }
        }
        val drag = rememberDraggableState { offset = (offset + it).coerceIn(-range, 0f) }

        BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(connection)) {
            LocalConfiguration.current // a resize between one and two panes recomposes
            val twoPane = twoPane
            // What the bar takes, with the system navigation under it; the pages run behind
            // neither.
            val bottom = with(density) { (if (hasBar && !twoPane) 72.dp else 0.dp).roundToPx() } + nav
            val pagesHeight = with(density) { (constraints.maxHeight - bottom).coerceAtLeast(0).toDp() }
            Header(
                text,
                Modifier
                    .fillMaxWidth()
                    .height(headerHeight + with(density) { inset.toDp() })
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            val y = offset.roundToInt()
                            // The cover goes where the header goes.
                            cover.translationY = (y + inset).toFloat()
                            placeable.place(0, y)
                        }
                    }
                    .draggable(drag, Orientation.Vertical, onDragStopped = { snap() })
            )
            Pages(
                twoPane,
                nav,
                Modifier
                    .fillMaxWidth()
                    .height(pagesHeight)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, (range + inset + offset).roundToInt())
                        }
                    }
            )
        }
    }

    @Composable
    private fun Header(text: @Composable ColumnScope.() -> Unit, modifier: Modifier) {
        val gradient = Brush.verticalGradient(
            listOf(colorResource(R.color.nav_bg_inv), themeColor(android.R.attr.colorBackground))
        )
        Box(modifier) {
            AndroidView({ bannerLeaf }, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().alpha(gradientAlpha).background(gradient))
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                // Where the cover sits.
                Spacer(Modifier.size(COVER_WIDTH, COVER_HEIGHT))
                Column(
                    Modifier.padding(start = 12.dp).weight(1f).height(COVER_HEIGHT),
                    verticalArrangement = Arrangement.Bottom,
                    content = text
                )
            }
        }
    }

    @Composable
    private fun Pages(twoPane: Boolean, nav: Int, modifier: Modifier) {
        val scope = rememberCoroutineScope()
        val wide = MediaPanes.isTwoPane(LocalConfiguration.current)
        BoxWithConstraints(modifier) {
            val width = constraints.maxWidth
            if (twoPane && listLeaf != null) {
                val half = with(LocalDensity.current) { (width / 2).toDp() }
                Row(Modifier.fillMaxSize()) {
                    Page(infoLeaf, infoScroll, false, infoBottomPadding, Modifier.width(half).fillMaxHeight())
                    Page(listLeaf, listScroll, false, 0, Modifier.weight(1f).fillMaxHeight(), listPattern)
                }
            } else {
                val position by animateFloatAsState(
                    tab.toFloat(),
                    tween(TAB_SLIDE_MS, easing = { AccelerateDecelerateInterpolator().getInterpolation(it) }),
                    label = "tab"
                )
                // An Info-only page in a wide window keeps to a readable width.
                Page(
                    infoLeaf, infoScroll, !hasListTab && wide, infoBottomPadding,
                    Modifier.fillMaxSize().graphicsLayer { translationX = -position * width }
                )
                if (listLeaf != null && hasListTab) Page(
                    listLeaf, listScroll, false, 0,
                    Modifier.fillMaxSize().graphicsLayer { translationX = (1f - position) * width },
                    listPattern,
                )
            }
            if (loadingLeaf != null) AndroidView(
                { loadingLeaf },
                Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(32.dp)
            )
            if (revealed && hasListTab && (twoPane || tab == 1) && listScroll.value > SCROLL_TOP_THRESHOLD) {
                // A round "back to the top" button, as on the media page's lists.
                val navBar = with(LocalDensity.current) { nav.toDp() }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = scrollTopMargin + navBar)
                        .size(48.dp)
                        .shadow(2.dp, CircleShape)
                        .background(themeColor(android.R.attr.colorBackground), CircleShape)
                        .clickable(interactionSource = null, indication = null) {
                            scope.launch { listScroll.animateScrollTo(0) }
                        }
                        .padding(12.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                        Modifier.fillMaxSize().rotate(90f),
                        tint = LocalViewColors.current.onSurface
                    )
                }
            }
        }
    }

    @Composable
    private fun Page(
        leaf: FrameLayout,
        scroll: ScrollState,
        capped: Boolean,
        bottomPadding: Int,
        modifier: Modifier,
        @DrawableRes pattern: Int? = null,
    ) {
        // Until it's revealed a page is there but not shown, as a GONE View would be.
        val shown = revealed
        Box(modifier.alpha(if (shown) 1f else 0f)) {
            if (pattern != null) PatternBackground(pattern, Modifier.matchParentSize())
            Box(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll, enabled = shown)
                    .padding(PaddingValues(bottom = with(LocalDensity.current) { bottomPadding.toDp() }))
            ) {
                AndroidView(
                    { leaf },
                    if (capped) Modifier.widthIn(max = MAX_INFO_WIDTH).fillMaxWidth().align(Alignment.TopCenter)
                    else Modifier.fillMaxWidth()
                )
            }
        }
    }

    companion object {
        val COVER_WIDTH = 112.dp
        val COVER_HEIGHT = 168.dp
        private val MAX_INFO_WIDTH = 840.dp
        private const val TAB_SLIDE_MS = 280
        private const val SCROLL_TOP_THRESHOLD = 400

        /** A header text's style: white over the banner, with a dark glow of [shadowRadius] pixels. */
        @Composable
        fun headerTextStyle(
            family: FontFamily,
            size: TextUnit,
            shadowRadius: Float,
            color: Color = colorResource(R.color.bg_white),
        ): TextStyle = viewText(family, size, color)
            .copy(shadow = Shadow(colorResource(R.color.bg_black), Offset.Zero, shadowRadius))
    }
}
