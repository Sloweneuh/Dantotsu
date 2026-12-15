package ani.dantotsu.media

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityCharacterBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.compose.ViewGridCells
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.themeColor
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The frame of the character and staff pages, as their CoordinatorLayout drew it: a 400dp banner
 * that scrolls away under the page with half its speed (`parallax`) and settles open or shut
 * (`exitUntilCollapsed|snap`), the title row pinned below it, the cover shrinking away over the
 * first 30% of the way, and the page — its top part, then a grid of media — under it all.
 */
class PersonPageFrame(
    private val activity: AppCompatActivity,
    private val binding: ActivityCharacterBinding,
) {
    /** Whether the page has loaded; until then a spinner shows under the title row. */
    var loaded by mutableStateOf(false)
    /** The grid's rows, below the page's top part; null for no grid at all. */
    var grid by mutableStateOf<(LazyGridScope.() -> Unit)?>(null)

    /** How far the header has scrolled up, in pixels: 0 down to minus its range. */
    private val headerOffset = mutableFloatStateOf(0f)
    private var collapsed = false

    private val banner =
        if (PrefManager.getVal(PrefName.BannerAnimations)) binding.characterBanner else binding.characterBannerNoKen
    private val bannerLeaf = leaf(banner, ViewGroup.LayoutParams.MATCH_PARENT)
    private val rowLeaf = leaf(binding.characterAccessContainer, ViewGroup.LayoutParams.WRAP_CONTENT)
    private val progressLeaf = leaf(
        binding.characterProgress,
        (48 * binding.root.resources.displayMetrics.density).roundToInt()
    )
    private val bodyLeaf = leaf(binding.characterBody, ViewGroup.LayoutParams.WRAP_CONTENT)

    init {
        binding.root.removeView(binding.characterParking)
        listOf(binding.characterClose, binding.quickSettings.root).forEach {
            (it.layoutParams as ViewGroup.MarginLayoutParams).topMargin += statusBarHeight
        }
        binding.characterFrame.setContent { ViewTheme { Frame() } }
    }

    private fun leaf(view: View, height: Int) = FrameLayout(view.context).apply {
        (view.parent as? ViewGroup)?.removeView(view)
        addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
    }

    /**
     * The cover follows the title row and shrinks away over the first [COLLAPSE_PERCENT] of the
     * header's way; past it, in immersive mode, the status bar takes the bar's colour.
     */
    private fun onOffsetChanged(offset: Int, range: Int, rowTop: Int) {
        val cover = binding.characterCover
        // The image's fixed height: the card may not be laid out yet the first time.
        cover.translationY = rowTop - COVER_GAP_DP * cover.resources.displayMetrics.density -
                binding.characterCoverImage.layoutParams.height
        val percentage = abs(offset) * 100 / range
        val cap = ((COLLAPSE_PERCENT - percentage) / COLLAPSE_PERCENT.toFloat()).coerceIn(0f, 1f)
        cover.scaleX = cap
        cover.scaleY = cap
        cover.cardElevation = 32f * cap
        cover.visibility = if (cap == 0f) View.GONE else View.VISIBLE
        val immersive: Boolean = PrefManager.getVal(PrefName.ImmersiveMode)
        if (percentage >= COLLAPSE_PERCENT && !collapsed) {
            collapsed = true
            if (immersive) activity.window.statusBarColor = ContextCompat.getColor(activity, R.color.nav_bg)
        }
        if (percentage <= COLLAPSE_PERCENT && collapsed) {
            collapsed = false
            if (immersive) activity.window.statusBarColor = ContextCompat.getColor(activity, R.color.transparent)
        }
    }

    @Composable
    private fun Frame() {
        val density = LocalDensity.current
        val status = statusBarHeight
        val bannerHeight = with(density) { BANNER_HEIGHT.roundToPx() } + status
        // exitUntilCollapsed: the banner leaves the status bar's height behind.
        val range = (bannerHeight - status).toFloat()
        var offset by headerOffset

        suspend fun snap() {
            val from = offset
            if (from == 0f || from == -range) return
            val to = if (from < -range / 2) -range else 0f
            val duration = ((1f + abs(to - from) / range) * 150).toInt()
            animate(from, to, animationSpec = tween(duration, easing = { 1f - (1f - it) * (1f - it) })) { value, _ ->
                offset = value
            }
        }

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
        val gridState = rememberLazyGridState()

        // The bar lifts once the page under it scrolls, as Material 3's AppBarLayout
        // (liftOnScroll) does, from the surface colour to the surface container's.
        val barColor by animateColorAsState(
            if (gridState.canScrollBackward) themeColor(com.google.android.material.R.attr.colorSurfaceContainer)
            else themeColor(com.google.android.material.R.attr.colorSurface),
            tween(APPBAR_ELEVATION_MS), label = "bar"
        )
        // CollapsingToolbarLayout's content scrim, faded in once less than twice the status
        // bar's height of the banner is left.
        val scrimShown = bannerHeight + offset < 2 * status
        val scrim by animateFloatAsState(
            if (scrimShown) 1f else 0f,
            tween(SCRIM_MS, easing = if (scrimShown) FastOutLinearInEasing else LinearOutSlowInEasing),
            label = "scrim"
        )
        val background = themeColor(android.R.attr.colorBackground)
        val gradient = Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), background))

        Layout(
            content = {
                Column(Modifier.draggable(drag, Orientation.Vertical, onDragStopped = { snap() })) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(with(density) { bannerHeight.toDp() })
                            .clipToBounds()
                    ) {
                        AndroidView(
                            { bannerLeaf },
                            Modifier.fillMaxSize().graphicsLayer { translationY = -offset * PARALLAX }
                        )
                        Box(Modifier.fillMaxSize().background(gradient))
                        if (scrim > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = scrim }.background(background))
                    }
                    AndroidView({ rowLeaf }, Modifier.fillMaxWidth().background(barColor))
                }
                Page(gridState)
            },
            modifier = Modifier.fillMaxSize().nestedScroll(connection),
        ) { measurables, constraints ->
            val loose = constraints.copy(minHeight = 0)
            val header = measurables[0].measure(loose.copy(maxHeight = Constraints.Infinity))
            val rowHeight = header.height - bannerHeight
            // The page fills what the header leaves at its smallest.
            val pageHeight = (constraints.maxHeight - rowHeight - status).coerceAtLeast(0)
            val page = measurables[1].measure(loose.copy(minHeight = pageHeight, maxHeight = pageHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                val y = offset.roundToInt()
                onOffsetChanged(y, range.toInt(), bannerHeight + y)
                page.place(0, header.height + y)
                header.place(0, y)
            }
        }
    }

    @Composable
    private fun Page(gridState: LazyGridState) {
        val density = LocalDensity.current
        val grid = grid
        val columns = (activity.resources.displayMetrics.run { widthPixels / density.density } / 124f).toInt()
        Box(Modifier.fillMaxSize()) {
            if (!loaded) {
                AndroidView({ progressLeaf }, Modifier.fillMaxWidth().padding(24.dp))
                return@Box
            }
            LazyVerticalGrid(
                columns = ViewGridCells(columns),
                // The grid sits 16dp in from the page's 12dp sides, and stops above the navigation.
                contentPadding = PaddingValues(
                    start = GRID_INSET, end = GRID_INSET,
                    bottom = if (grid != null) 64.dp + with(density) { navBarHeight.toDp() } else 0.dp,
                ),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
            ) {
                item(key = "top", span = { GridItemSpan(maxLineSpan) }) {
                    // The top part spans the page's full width, out past the grid's inset.
                    AndroidView({ bodyLeaf }, Modifier.layout { measurable, constraints ->
                        val inset = GRID_INSET.roundToPx()
                        val width = constraints.maxWidth + 2 * inset
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(-inset, 0) }
                    })
                }
                if (grid != null) {
                    item(key = "gridTop", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
                    grid()
                }
            }
        }
    }

    companion object {
        private val BANNER_HEIGHT = 400.dp
        private val GRID_INSET = 28.dp
        private const val COVER_GAP_DP = 32f
        private const val COLLAPSE_PERCENT = 30
        private const val PARALLAX = 0.5f
        private const val SCRIM_MS = 600
        private const val APPBAR_ELEVATION_MS = 150
    }
}
