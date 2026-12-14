package ani.dantotsu.settings.quicktiles

import android.content.Intent
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import ani.dantotsu.R
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.compose.Fonts
import ani.dantotsu.ui.compose.LocalViewColors
import ani.dantotsu.ui.compose.themeColor
import ani.dantotsu.ui.compose.viewText
import ani.dantotsu.util.animationsEnabled
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

const val QUICK_TILE_COLUMNS = 4
const val QUICK_TILE_ROWS = 4

/** Height one grid row occupies, tile plus its margins. */
fun quickTileRowHeightPx(density: Float) = (80 * density).toInt()

/**
 * An extension's launcher icon is artwork rather than a 24dp glyph, so it needs the room to read
 * as one — especially on a small tile, where it is the only thing in the box.
 */
internal fun quickTileIconDp(large: Boolean, isExtension: Boolean) = when {
    isExtension && !large -> 40
    isExtension -> 30
    large -> 24
    else -> 30
}

private val TILE_HEIGHT = 72.dp
private val TILE_RADIUS = 36.dp

/** The gutter around a tile inside its cell: half the 8dp between two tiles. */
private val CELL_INSET = 4.dp
private val TILE_PADDING = 14.dp
private val TEXT_GAP = 10.dp

/** The swap between the tile pages and the editor, at animation speed 1. */
private const val EDIT_SWAP_MS = 450

private const val RELIGHT_MS = 240

/** How long a reorder takes to slide the other tiles aside, as RecyclerView's item animator did. */
private const val MOVE_MS = 250

// Timed off a screen recording of the Android 17 panel resizing a tile: the bulk of the motion runs
// ~300ms, then a long sub-pixel settle that gives away a spring. Only the bulk is matched.
private const val TAP_RESIZE_MS = 300
private const val DRAG_SETTLE_MS = 160

/** How long a tile let go of over the shelf takes to fade out where it was dropped. */
private const val DROP_MS = 200

/** How small a tile dropped on the shelf has shrunk by the time it has faded out. */
private const val DROP_END_SCALE = 0.85f

private const val HISTORY_LIMIT = 20

/**
 * How far from the resize pill a touch still counts as grabbing it: past the tile into the gutter
 * and the neighbour's edge, but well short of the neighbour's middle, which has to stay tappable.
 */
private val HANDLE_REACH = 22.dp

/** The outline round the arrangement stands this far off its first and last rows (px, as it was). */
private const val BORDER_PADDING_PX = 18

/** Extra space above a page's first row in the editor, with the page separator through its middle. */
private val SEPARATOR_GAP = 12.dp
private val SEPARATOR_INSET = 20.dp
private const val SEPARATOR_ALPHA = 0.6f

/** View animation's default curve, which RecyclerView's item animator and ValueAnimator use. */
private val AccelerateDecelerate = Easing { (cos((it + 1) * PI) / 2.0).toFloat() + 0.5f }

/** A FrameLayout's centring: the odd pixel left over goes after. */
private val ViewCentered = Alignment { size, space, _ ->
    IntOffset((space.width - size.width) / 2, (space.height - size.height) / 2)
}
private val ViewCenterStart = Alignment { size, space, _ -> IntOffset(0, (space.height - size.height) / 2) }
private val ViewCenterEnd = Alignment { size, space, _ ->
    IntOffset(space.width - size.width, (space.height - size.height) / 2)
}

/**
 * GridLayoutManager's column edges across [total] pixels: what an even split leaves over is spread
 * across the columns rather than given to the first ones.
 */
private fun columnBorders(total: Int, count: Int = QUICK_TILE_COLUMNS): IntArray {
    val borders = IntArray(count + 1)
    val perSpan = total / count
    val remainder = total % count
    var consumed = 0
    var additional = 0
    for (i in 1..count) {
        var size = perSpan
        additional += remainder
        if (additional > 0 && count - additional < remainder) {
            size += 1
            additional -= count
        }
        consumed += size
        borders[i] = consumed
    }
    return borders
}

/** Where a run of tiles goes in a [QUICK_TILE_COLUMNS]-wide grid: (row, first column) each. */
private fun gridCells(tiles: List<PlacedTile>): List<Pair<Int, Int>> {
    var row = 0
    var used = 0
    return tiles.map { placed ->
        val span = placed.size.columns
        if (used + span > QUICK_TILE_COLUMNS) {
            row++
            used = 0
        }
        (row to used).also { used += span }
    }
}

/**
 * One tile panel: its pages, its editor, and the switch between them. Works off a [TileCatalogue],
 * so the quick-settings and search sheets are the same screen with different tiles in it.
 */
class TilePanelState(
    val catalogue: TileCatalogue,
    val host: QuickTileHost,
    /** Unusable tiles are greyed in place rather than dropped; see [QuickTile.isUsable]. */
    val offline: Boolean,
) {
    var editing by mutableStateOf(false)
        private set

    var pages by mutableStateOf(TileCatalogue.paginate(catalogue.placed(), QUICK_TILE_COLUMNS, QUICK_TILE_ROWS))
        private set

    /** The page edit mode was opened from, to go back to when it closes. */
    internal var editedFromPage = 0

    /** Bumped when a toggle flips, so the tiles read their state again. */
    internal var tileVersion by mutableIntStateOf(0)

    // ---- Editor ----

    /** The arrangement being edited. Entries are replaced, never changed, so Compose sees a resize. */
    internal val placed = mutableStateListOf<PlacedTile>()
    internal var selectedId by mutableStateOf<String?>(null)
    internal var canUndo by mutableStateOf(false)
    private val history = ArrayDeque<List<PlacedTile>>()

    /** The catalogue as the editor's shelf lists it, read once per visit: extensions are looked up. */
    internal var shelf: List<QuickTile> = emptyList()
        private set
    internal var categories: List<TileCategory> = emptyList()
        private set

    /** The editor's column width as its last layout had it. */
    internal var columnWidth = 1f

    /** How the next layout change moves the tiles: 0 is in one step. */
    internal var motionMs = 0

    // Live resize: the selected tile stretched by [stretchTravel] px from its width when it began.
    internal var stretchId by mutableStateOf<String?>(null)
    internal var stretchTravel by mutableFloatStateOf(0f)
    internal var stretchStart: TileSize? = null

    // Reorder drag: the tile being carried, where it was drawn when picked up, and how far it is.
    internal var dragId by mutableStateOf<String?>(null)
    internal var dragOrigin by mutableStateOf(Offset.Zero)
    internal var dragDelta by mutableStateOf(Offset.Zero)
    internal var dropOntoShelf by mutableStateOf(false)
    internal var reorderRecorded = false

    /** A tile let go of over the shelf, fading out where it was dropped before it is taken off. */
    internal var droppingId by mutableStateOf<String?>(null)
    internal val dropProgress = Animatable(0f)

    fun enterEditor(page: Int) {
        if (editing) return
        editedFromPage = page
        shelf = catalogue.all
        categories = shelf.map { it.category }.distinct()
        placed.clear()
        placed += catalogue.placed()
        history.clear()
        canUndo = false
        selectedId = null
        motionMs = 0
        editing = true
    }

    fun leaveEditor() {
        if (!editing) return
        // Re-paginate: sizes and membership may both have changed under the editor.
        pages = TileCatalogue.paginate(catalogue.placed(), QUICK_TILE_COLUMNS, QUICK_TILE_ROWS)
        editing = false
    }

    /**
     * Snapshots taken before each edit. The arrangement is written as you go, so without this a
     * mis-tapped Remove or Reset would be gone for good the moment the sheet closed.
     */
    internal fun snapshot() {
        history.addLast(placed.toList())
        if (history.size > HISTORY_LIMIT) history.removeFirst()
        canUndo = true
    }

    internal fun save() = catalogue.save(placed.toList())

    fun undo() {
        val previous = history.removeLastOrNull() ?: return
        motionMs = 0
        placed.clear()
        placed += previous
        selectedId = null
        save()
        canUndo = history.isNotEmpty()
    }

    fun removeSelected() {
        val id = selectedId ?: return
        snapshot()
        motionMs = 0
        placed.removeAll { it.tile.id == id }
        selectedId = null
        save()
    }

    /** Back to the arrangement a fresh install would have. */
    fun reset() {
        snapshot()
        motionMs = 0
        placed.clear()
        placed += catalogue.defaults()
        selectedId = null
        save()
    }

    internal fun add(tile: QuickTile) {
        snapshot()
        motionMs = 0
        placed += PlacedTile(tile, TileSize.LARGE)
        save()
    }

    internal fun select(id: String?) {
        motionMs = 0
        selectedId = id
    }

    internal fun move(from: Int, to: Int) {
        if (from == to) return
        // Once per drag: undo steps back over the whole gesture rather than each hop of it.
        if (!reorderRecorded) {
            snapshot()
            reorderRecorded = true
        }
        motionMs = MOVE_MS
        placed.add(to, placed.removeAt(from))
    }

    /** Puts [id] at [size], the grid reflowing around it over [ms]. Not saved: see [endStretch]. */
    internal fun resize(id: String, size: TileSize, ms: Int) {
        val index = placed.indexOfFirst { it.tile.id == id }
        if (index < 0) return
        motionMs = ms
        if (placed[index].size != size) placed[index] = PlacedTile(placed[index].tile, size)
    }
}

/**
 * The panel: the pages with the page dots and edit button under them, or the editor in their place.
 *
 * @param scroll the sheet's scroll, so the swap animates only as much of the height as shows.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun TilePanel(state: TilePanelState, footerText: String?, scroll: ScrollState?) {
    val view = LocalView.current
    val speed = remember { PrefManager.getVal<Float>(PrefName.AnimationSpeed) }
    val animate = remember { animationsEnabled }
    val total = if (animate) (EDIT_SWAP_MS * speed).toInt() else 0
    val outMs = (total * 0.35f).toInt()
    val inMs = total - outMs
    val pagerState = rememberPagerState(state.editedFromPage) { state.pages.size }

    Column(Modifier.fillMaxWidth()) {
        SharedTransitionLayout {
            AnimatedContent(
                targetState = state.editing,
                modifier = Modifier.padding(horizontal = 12.dp),
                transitionSpec = {
                    if (total == 0) (fadeIn(snap()) togetherWith fadeOut(snap()))
                        .using(SizeTransform(clip = false) { _, _ -> snap() })
                    else swapTransform(targetState, total, outMs, inMs, view, scroll)
                },
                label = "tilePanel",
            ) { editing ->
                val bounds = BoundsTransform { _, _ ->
                    if (total == 0) snap()
                    else if (editing) tween(total, easing = FastOutSlowInEasing)
                    else tween(inMs, delayMillis = outMs, easing = LinearOutSlowInEasing)
                }
                val shared = SharedTiles(this@SharedTransitionLayout, this, bounds)
                if (editing) TileEditor(state, shared)
                else TilePages(state, pagerState, shared)
            }
        }
        Footer(state, pagerState, footerText, total, outMs, inMs)
    }
}

/** The swap: what has no counterpart fades, and the panel's height runs as far as shows. */
private fun swapTransform(entering: Boolean, total: Int, outMs: Int, inMs: Int, view: View, scroll: ScrollState?) =
    ContentTransform(
        if (entering) fadeIn(tween(total, easing = FastOutSlowInEasing))
        else fadeIn(tween(inMs, delayMillis = outMs, easing = FastOutSlowInEasing)),
        fadeOut(tween(outMs, easing = FastOutLinearInEasing)),
        sizeTransform = SizeTransform(clip = false) { initial, target ->
                // Only what shows is animated: past the cap the sheet is at its tallest and the
                // rest only adds to what its scroll hides.
                val cap = visibleHeightCap(view, scroll, initial.height)
                val from = initial.height.coerceAtMost(cap)
                val to = target.height.coerceAtMost(cap)
                keyframes {
                    durationMillis = total
                    IntSize(initial.width, from) at 0 using FastOutSlowInEasing
                    IntSize(target.width, to) at (total - 1).coerceAtLeast(1)
                    target at total
                }
            },
    )

/** What a tile needs to travel between the pages and the editor as the same tile. */
@OptIn(ExperimentalSharedTransitionApi::class)
private class SharedTiles(
    val scope: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val bounds: BoundsTransform,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.sharedTile(shared: SharedTiles, id: String): Modifier = with(shared.scope) {
    this@sharedTile.sharedBounds(
        rememberSharedContentState("tile:$id"),
        shared.visibility,
        boundsTransform = shared.bounds,
    )
}

/**
 * The tallest the panel can be with every pixel of it changing what's on screen: the height at
 * which the sheet reaches the top of its window.
 */
private fun visibleHeightCap(view: View, scroll: ScrollState?, panelHeight: Int): Int {
    val compose = view.parent as? View ?: return Int.MAX_VALUE
    val sheet = compose.parent as? View ?: return Int.MAX_VALUE
    val window = sheet.parent as? View ?: return Int.MAX_VALUE
    // How far the content already runs past the sheet, or how much room the sheet still has to
    // grow; only one of the two is ever non-zero.
    val overflow = scroll?.maxValue ?: 0
    // Edge to edge, the sheet pads itself below the status bar (or the cutout) once it reaches the
    // top, so it tops out that much lower than the window's edge.
    val loc = IntArray(2).also(window::getLocationOnScreen)
    val topInset = ViewCompat.getRootWindowInsets(sheet)?.getInsets(
        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    )?.top ?: 0
    val padding = ((topInset - loc[1]).coerceAtLeast(0) - sheet.paddingTop).coerceAtLeast(0)
    val room = (window.height - sheet.height - padding).coerceAtLeast(0)
    return panelHeight - overflow + room
}

// -------------------------------------------------------------------------------------------------
// The tile
// -------------------------------------------------------------------------------------------------

/** How a tile is painted, as the pages and the editor each have it. */
private class TileLook(
    val lit: Boolean,
    /** Greyed: unusable on the pages, already placed (or unavailable) on the shelf. */
    val dimmed: Boolean,
    val state: String?,
)

@Composable
private fun tileColors(lit: Boolean): Pair<Color, Color> {
    val primary = themeColor(androidx.appcompat.R.attr.colorPrimary)
    val onPrimary = themeColor(com.google.android.material.R.attr.colorOnPrimary)
    val surfaceVariant = themeColor(com.google.android.material.R.attr.colorSurfaceVariant)
    val onSurfaceVariant = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
    return if (lit) primary to onPrimary else surfaceVariant to onSurfaceVariant
}

/**
 * A tile's face, [largeness] of the way from small (icon centred, no text) to large (icon at the
 * start, label beside it). In between only while it resizes: the label is laid out at a large
 * tile's width throughout and fades rather than re-wrapping, and the icon travels and grows.
 */
@Composable
private fun TileFace(
    tile: QuickTile,
    host: QuickTileHost,
    largeness: Float,
    look: TileLook,
    background: Color,
    foreground: Color,
    selected: Boolean,
    /** The label's width while the tile is between sizes: a large tile's. */
    largeWidth: Int?,
    modifier: Modifier = Modifier,
    /** Clicks and ripples, inside the tile's rounded shape. */
    inner: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val extension = tile as? QuickTile.Extension
    val artwork = remember(tile) { extension?.loadIcon(host) }
    val remoteIcon = extension?.iconUrl?.takeIf { artwork == null && it.isNotBlank() }
    val isArt = artwork != null || remoteIcon != null
    val label = remember(tile) { tile.label(host).toString() }
    val shape = RoundedCornerShape(TILE_RADIUS)
    val primary = themeColor(androidx.appcompat.R.attr.colorPrimary)
    Layout(
        content = {
            when {
                artwork != null -> Box(Modifier.drawBehind {
                    drawIntoCanvas { canvas ->
                        artwork.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                        artwork.draw(canvas.nativeCanvas)
                    }
                })

                remoteIcon != null -> AndroidView(
                    factory = { ImageView(it) },
                    update = {
                        // The generic glyph goes in first, for while the fetch is in flight.
                        if (it.tag != remoteIcon) {
                            it.tag = remoteIcon
                            it.setImageResource(tile.icon)
                            it.loadImage(remoteIcon)
                        }
                    },
                )

                else -> Icon(painterResource(tile.icon), null, tint = foreground)
            }
            if (largeness > 0f) {
                Column(
                    Modifier
                        .alpha(largeness)
                        .padding(end = if (selected) 30.dp else 0.dp)
                ) {
                    Text(
                        label,
                        style = viewText(Fonts.poppinsBold, 13.sp, foreground),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (look.state != null) {
                        Text(
                            look.state,
                            modifier = Modifier.alpha(0.7f),
                            style = viewText(Fonts.poppins, 11.sp, foreground),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        modifier = modifier
            .graphicsLayer { alpha = if (look.dimmed) 0.4f else 1f }
            .clip(shape)
            .background(background)
            .then(inner)
            .then(if (selected) Modifier.drawWithContent {
                drawContent()
                // The selection ring as a GradientDrawable strokes it: centred on a rect inset by
                // half its width, the corners no rounder than half that rect's height.
                val stroke = 2.dp.toPx()
                val h = size.height - stroke
                drawRoundRect(
                    primary,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, h),
                    cornerRadius = CornerRadius(minOf(TILE_RADIUS.toPx(), h / 2)),
                    style = Stroke(stroke),
                )
            } else Modifier),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val pad = TILE_PADDING.roundToPx()
        val iconLarge = quickTileIconDp(true, isArt).dp.roundToPx()
        val iconSmall = quickTileIconDp(false, isArt).dp.roundToPx()
        val iconSize = (iconSmall + (iconLarge - iconSmall) * largeness).roundToInt()
        val icon = measurables[0].measure(Constraints.fixed(iconSize, iconSize))
        val gap = TEXT_GAP.roundToPx()
        val textWidth = ((largeWidth ?: w) - 2 * pad - iconLarge - gap).coerceAtLeast(0)
        val text = measurables.getOrNull(1)?.measure(Constraints(minWidth = textWidth, maxWidth = textWidth))
        layout(w, h) {
            val iconX = when (largeness) {
                0f -> pad + (w - 2 * pad - iconSize) / 2
                1f -> pad
                else -> {
                    val centre = w / 2f + (pad + iconLarge / 2f - w / 2f) * largeness
                    (centre - iconSize / 2f).roundToInt()
                }
            }
            icon.place(iconX, (h - iconSize) / 2)
            text?.place(pad + iconLarge + gap, (h - text.height) / 2)
        }
    }
}

/** The number on a tile with something waiting behind it. */
@Composable
private fun CountBadge(count: Int, modifier: Modifier) {
    Box(
        modifier
            .size(18.dp)
            .background(themeColor(androidx.appcompat.R.attr.colorError), CircleShape),
        contentAlignment = ViewCentered,
    ) {
        // Across the whole badge and centred within it, as a TextView centres: at a fraction of a
        // pixel, where a Text of its own width would sit on a whole one.
        Text(
            count.toString(),
            modifier = Modifier.fillMaxWidth(),
            style = viewText(Fonts.poppinsSemiBold, 12.sp, themeColor(com.google.android.material.R.attr.colorOnError)),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
        )
    }
}

// -------------------------------------------------------------------------------------------------
// Pages
// -------------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TilePages(state: TilePanelState, pagerState: PagerState, shared: SharedTiles) {
    val density = LocalDensity.current
    val rowPx = quickTileRowHeightPx(density.density)
    val pages = state.pages
    val rows = remember(pages) {
        pages.maxOfOrNull { page -> (gridCells(page).maxOfOrNull { it.first } ?: 0) + 1 } ?: 1
    }
    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { (rows * rowPx).toDp() }),
        verticalAlignment = Alignment.Top,
    ) { index ->
        TileGrid(pages[index]) { placed ->
            PageTile(state, placed, shared) { state.enterEditor(pagerState.currentPage) }
        }
    }
}

/** A grid of [tiles] laid out as GridLayoutManager laid them: row by row, columns spread evenly. */
@Composable
private fun TileGrid(tiles: List<PlacedTile>, tile: @Composable (PlacedTile) -> Unit) {
    val density = LocalDensity.current
    val rowPx = quickTileRowHeightPx(density.density)
    Layout(content = { tiles.forEach { tile(it) } }) { measurables, constraints ->
        val borders = columnBorders(constraints.maxWidth)
        val cells = gridCells(tiles)
        val placeables = measurables.mapIndexed { i, m ->
            val (_, col) = cells[i]
            m.measure(Constraints.fixed(borders[col + tiles[i].size.columns] - borders[col], rowPx))
        }
        val height = ((cells.maxOfOrNull { it.first } ?: -1) + 1) * rowPx
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, p ->
                val (row, col) = cells[i]
                p.place(borders[col], row * rowPx)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageTile(state: TilePanelState, placed: PlacedTile, shared: SharedTiles, edit: () -> Unit) {
    val host = state.host
    val tile = placed.tile
    val view = LocalView.current
    val version = state.tileVersion
    val usable = remember(tile, version) { tile.isUsable(state.offline) }
    val on = remember(tile, version) { (tile as? QuickTile.Toggle)?.isOn() == true }
    val lit = tile is QuickTile.Toggle && on
    val (bg, fg) = tileColors(lit)
    val spec = if (animationsEnabled) tween<Color>(RELIGHT_MS, easing = FastOutSlowInEasing) else snap()
    val background by animateColorAsState(bg, spec, label = "tileBg")
    val foreground by animateColorAsState(fg, spec, label = "tileFg")
    val stateText = (tile as? QuickTile.Toggle)?.takeIf { usable }?.let {
        stringResource(if (on) R.string.quick_tile_on else R.string.quick_tile_off)
    }
    val attention = remember(tile, version) {
        (tile as? QuickTile.Action)?.takeIf { usable }?.attentionCount?.invoke() ?: 0
    }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val large = placed.size == TileSize.LARGE
    Box(Modifier.fillMaxSize()) {
        TileFace(
            tile, host, if (large) 1f else 0f,
            TileLook(lit, dimmed = !usable, state = stateText),
            background, foreground, selected = false, largeWidth = null,
            modifier = Modifier
                .padding(CELL_INSET)
                .fillMaxSize()
                .sharedTile(shared, tile.id)
                .onGloballyPositioned { coordinates = it },
            inner = Modifier.combinedClickable(
                    onClick = {
                        if (!usable) return@combinedClickable
                        // Launches from here grow out of this tile; see QuickTileHost.launch.
                        coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.let { b ->
                            host.origin = view
                            host.originBounds = Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                        }
                        activateTile(host, tile) { state.tileVersion++ }
                    },
                    onLongClick = {
                        // A tile with its own long-press action — a toggle's config screen, a search
                        // tile's "pin to home screen" — runs that; anything else opens the editor.
                        val custom = when (tile) {
                            is QuickTile.Toggle -> tile.onLongClick
                            is QuickTile.Action -> tile.onLongClick
                            else -> null
                        }?.takeIf { usable }
                        if (custom != null) custom(host) else edit()
                    },
                ),
        )
        if (attention > 0) CountBadge(attention, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp))
    }
}

/** Runs a tile's action, or flips its preference and relights it. */
private fun activateTile(host: QuickTileHost, tile: QuickTile, relight: () -> Unit) {
    when (tile) {
        is QuickTile.Action -> tile.onClick(host)
        is QuickTile.Extension -> {
            host.launch(
                Intent(host.activity, ani.dantotsu.settings.ExtensionBrowseActivity::class.java)
                    .putExtra(ani.dantotsu.settings.ExtensionBrowseActivity.EXTRA_PKG, tile.pkgName)
                    .putExtra(ani.dantotsu.settings.ExtensionBrowseActivity.EXTRA_TYPE, tile.type)
            )
            host.dismiss()
        }

        is QuickTile.Toggle -> {
            tile.setOn(host, !tile.isOn())
            // The offline tile tears the sheet down as part of switching pages; every other
            // toggle just relights in place.
            relight()
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Footer
// -------------------------------------------------------------------------------------------------

@Composable
private fun Footer(
    state: TilePanelState,
    pagerState: PagerState,
    footerText: String?,
    total: Int,
    outMs: Int,
    inMs: Int,
) {
    val colors = LocalViewColors.current
    val showing = !state.editing
    // Out with the pages as the editor comes in, back with them as it goes.
    val enter = if (total == 0) fadeIn(snap()) else fadeIn(tween(inMs, delayMillis = outMs, easing = FastOutSlowInEasing))
    val exit = if (total == 0) fadeOut(snap()) else fadeOut(tween(outMs, easing = FastOutLinearInEasing))
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 16.dp, end = 8.dp)
    ) {
        if (footerText != null) {
            AnimatedVisibility(showing, Modifier.align(ViewCenterStart), enter = enter, exit = exit) {
                Text(
                    footerText,
                    modifier = Modifier.alpha(0.5f),
                    style = viewText(Fonts.poppins, 11.sp, colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedVisibility(showing && state.pages.size > 1, Modifier.align(ViewCentered), enter = enter, exit = exit) {
            PageIndicator(pagerState, state.pages.size)
        }
        AnimatedVisibility(showing, Modifier.align(ViewCenterEnd), enter = enter, exit = exit) {
            IconButton40(R.drawable.ic_round_edit_outline_24, stringResource(R.string.quick_tiles_edit)) {
                state.enterEditor(pagerState.currentPage)
            }
        }
    }
}

/** An ImageButton: [size] square, a borderless ripple, the icon [padding] in from its edges. */
@Composable
private fun IconButton40(icon: Int, description: String, size: Int = 40, padding: Int = 8, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size.dp)
            .clickable(
                remember { MutableInteractionSource() },
                ripple(bounded = false),
                onClick = onClick,
            )
            .padding(padding.dp)
    ) {
        Icon(painterResource(icon), description, Modifier.fillMaxSize(), tint = LocalViewColors.current.onBackground)
    }
}

/**
 * The dot-and-dash page indicator Android uses under its quick settings pages: every page is a dot,
 * the current one stretches into a dash, and the dash slides with the swipe.
 */
@Composable
private fun PageIndicator(pagerState: PagerState, count: Int) {
    val active = themeColor(androidx.appcompat.R.attr.colorPrimary)
    val inactive = themeColor(com.google.android.material.R.attr.colorOutline)
    val density = LocalDensity.current
    val dot = with(density) { 6.dp.toPx() }
    val dash = with(density) { 20.dp.toPx() }
    val gap = with(density) { 6.dp.toPx() }
    val width = dash + (count - 1) * dot + (count - 1) * gap
    Canvas(Modifier.size(with(density) { width.toInt().toDp() }, with(density) { dot.toInt().toDp() })) {
        val at = pagerState.currentPage + pagerState.currentPageOffsetFraction
        val position = floor(at).toInt()
        val offset = at - position
        var x = (size.width - width) / 2f
        val radius = dot / 2f
        val centreY = size.height / 2f
        for (i in 0 until count) {
            // How much of the dash this page owns: 1 at rest on it, sliding to 0 as the next takes over.
            val share = when (i) {
                position -> 1f - offset
                position + 1 -> offset
                else -> 0f
            }
            val itemWidth = dot + (dash - dot) * share
            val color = if (share > 0f) active.copy(alpha = ((255 * (0.4f + 0.6f * share)).toInt()) / 255f)
            else inactive.copy(alpha = 110 / 255f)
            drawRoundRect(color, Offset(x, centreY - radius), Size(itemWidth, dot), CornerRadius(radius))
            x += itemWidth + gap
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Editor
// -------------------------------------------------------------------------------------------------

/** A Material button from the layouts, for the editor's Remove and Reset. */
@Composable
private fun EditorButton(text: Int, paddingDp: Int, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val label = stringResource(text)
    AndroidView(
        factory = { context ->
            (LayoutInflater.from(context).inflate(R.layout.quick_tiles_button, FrameLayout(context), false) as MaterialButton).apply {
                val pad = (paddingDp * resources.displayMetrics.density).toInt()
                setPaddingRelative(pad, paddingTop, pad, paddingBottom)
            }
        },
        modifier = modifier.height(40.dp),
        update = {
            it.text = label
            it.isEnabled = enabled
            it.setOnClickListener { onClick() }
        },
    )
}

@Composable
private fun TileEditor(state: TilePanelState, shared: SharedTiles) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Box(Modifier.align(ViewCenterStart)) {
                IconButton40(R.drawable.ic_round_arrow_back_ios_new_24, stringResource(R.string.quick_tiles_done)) {
                    state.leaveEditor()
                }
            }
            Row(Modifier.align(ViewCenterEnd), verticalAlignment = Alignment.CenterVertically) {
                // Only once there is something to undo, as in the system panel.
                if (state.canUndo) {
                    Box(Modifier.padding(end = 4.dp)) {
                        IconButton40(R.drawable.ic_round_undo_24, stringResource(R.string.quick_tiles_undo), size = 36, padding = 7) {
                            state.undo()
                        }
                    }
                }
                // Nothing selected means nothing to remove; Android greys the button out too.
                EditorButton(R.string.quick_tiles_remove, 20, enabled = state.selectedId != null) {
                    state.removeSelected()
                }
            }
        }
        EditorGrid(state, shared)
        // Below the whole catalogue rather than up in the toolbar: throwing the arrangement away is
        // the last thing on the screen, not something to brush past on the way in.
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 8.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            EditorButton(R.string.quick_tiles_reset, 24, modifier = Modifier.align(ViewCentered)) { state.reset() }
        }
    }
}

/** One row of the editor's list. */
private sealed class EditorItem(val key: String) {
    class Placed(val placed: PlacedTile) : EditorItem("p:" + placed.tile.id)
    class Header(val category: TileCategory) : EditorItem("h:" + category.label)
    class Shelf(val tile: QuickTile) : EditorItem("s:" + tile.id)
}

/** Where an item sits and how big it is, eased towards where the layout puts it. */
private class Motion(x: Float, y: Float, width: Float, largeness: Float) {
    val x = Animatable(x)
    val y = Animatable(y)
    val width = Animatable(width)
    val largeness = Animatable(largeness)
    var tx = x
    var ty = y
    var tw = width
    var tl = largeness
    val interaction = MutableInteractionSource()
}

private fun CoroutineScope.ease(anim: Animatable<Float, AnimationVector1D>, target: Float, ms: Int) {
    launch {
        if (ms <= 0) anim.snapTo(target)
        else anim.animateTo(target, tween(ms, easing = AccelerateDecelerate))
    }
}

/** What the last layout pass worked out, for the outline and for hit-testing touches. */
private class EditorGeometry {
    var arrangementBottom = 0
    var separators: List<Int> = emptyList()
    /** Every item's displayed bounds, by key, in list order. */
    var bounds: List<Pair<EditorItem, Rect>> = emptyList()
    /** Where the layout puts each item, ignoring any movement still under way. */
    var targets: Map<String, Rect> = emptyMap()
    var column = 1f
}

/**
 * The edit surface: the arrangement on top, inside its outline and broken by a dashed line where a
 * page ends, then the shelf holding the whole catalogue grouped by category.
 *
 * A tile in the arrangement is dragged after a long press to move it — onto the shelf to take it
 * off — and tapped to select it; the selected one grows a ring and a resize handle. A shelf tile
 * carries a "+" while unplaced, and is dimmed and inert once it is on the panel.
 */
@Composable
private fun EditorGrid(state: TilePanelState, shared: SharedTiles) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val rowPx = quickTileRowHeightPx(density.density)
    val outline = themeColor(com.google.android.material.R.attr.colorOutline)
    val motions = remember { HashMap<String, Motion>() }
    val geometry = remember { EditorGeometry() }
    var borderBottom by remember { mutableIntStateOf(0) }
    var separatorYs by remember { mutableStateOf(emptyList<Float>()) }

    val placedIds = state.placed.map { it.tile.id }.toSet()
    val items = buildList {
        state.placed.forEach { add(EditorItem.Placed(it)) }
        // Fixed catalogue order, so a tile never moves around the shelf as the panel changes.
        state.categories.forEach { category ->
            val tiles = state.shelf.filter { it.category == category }
            if (tiles.isEmpty()) return@forEach
            add(EditorItem.Header(category))
            tiles.forEach { add(EditorItem.Shelf(it)) }
        }
    }

    Layout(
        content = {
            items.forEach { item ->
                androidx.compose.runtime.key(item.key) {
                    when (item) {
                        is EditorItem.Header -> ShelfHeader(item.category)
                        is EditorItem.Placed -> PlacedCell(state, item.placed, motions[item.key], shared)
                        is EditorItem.Shelf -> ShelfCell(state, item.tile, item.tile.id !in placedIds, motions[item.key])
                    }
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                if (state.placed.isEmpty()) return@drawBehind
                // The outline: a GradientDrawable's stroke, inside its bounds.
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    outline,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, borderBottom - stroke),
                    cornerRadius = CornerRadius(28.dp.toPx()),
                    style = Stroke(stroke),
                )
                val inset = SEPARATOR_INSET.toPx()
                separatorYs.forEach { y ->
                    drawLine(
                        outline.copy(alpha = SEPARATOR_ALPHA),
                        Offset(inset, y), Offset(size.width - inset, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                    )
                }
            }
            .pointerInput(state) { editorGestures(state, geometry, motions, view, scope) },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val borders = columnBorders(width)
        geometry.column = width / QUICK_TILE_COLUMNS.toFloat()
        state.columnWidth = geometry.column

        // The arrangement: GridLayoutManager's rows, the outline's padding on its first and last,
        // and the separator's gap above each page's first row.
        val placed = state.placed
        val cells = gridCells(placed)
        val lastRow = cells.maxOfOrNull { it.first } ?: -1
        val pageStarts = HashSet<Int>().apply {
            var first = 0
            TileCatalogue.paginate(placed, QUICK_TILE_COLUMNS, QUICK_TILE_ROWS).dropLast(1).forEach { page ->
                first += page.size
                if (first < placed.size) add(cells[first].first)
            }
        }
        val gap = SEPARATOR_GAP.roundToPx()
        val rowTops = IntArray(lastRow + 1)
        var y = 0
        val separators = mutableListOf<Int>()
        for (row in 0..lastRow) {
            var top = if (row == 0) BORDER_PADDING_PX else 0
            if (row > 0 && row in pageStarts) {
                top += gap
                separators += y + gap / 2
            }
            rowTops[row] = y + top
            y += top + rowPx + if (row == lastRow) BORDER_PADDING_PX else 0
        }
        val arrangementBottom = y

        val targets = HashMap<String, Rect>()
        placed.forEachIndexed { i, p ->
            val (row, col) = cells[i]
            targets["p:" + p.tile.id] = Rect(borders[col], rowTops[row], borders[col + p.size.columns], rowTops[row] + rowPx)
        }

        // The shelf: headers across the width, tiles two to a row.
        val placeables = arrayOfNulls<androidx.compose.ui.layout.Placeable>(items.size)
        var shelfColumn = 0
        items.forEachIndexed { i, item ->
            when (item) {
                is EditorItem.Header -> {
                    if (shelfColumn != 0) {
                        y += rowPx
                        shelfColumn = 0
                    }
                    val p = measurables[i].measure(Constraints(minWidth = width, maxWidth = width))
                    placeables[i] = p
                    targets[item.key] = Rect(0, y, width, y + p.height)
                    y += p.height
                }

                is EditorItem.Shelf -> {
                    val col = shelfColumn * 2
                    targets[item.key] = Rect(borders[col], y, borders[col + 2], y + rowPx)
                    shelfColumn++
                    if (shelfColumn == 2) {
                        y += rowPx
                        shelfColumn = 0
                    }
                }

                else -> Unit
            }
        }
        if (shelfColumn != 0) y += rowPx
        val height = y

        // Ease every item towards its target.
        val ms = state.motionMs
        items.forEach { item ->
            val target = targets[item.key] ?: return@forEach
            val l = if (item is EditorItem.Placed && item.placed.size == TileSize.SMALL) 0f else 1f
            val motion = motions.getOrPut(item.key) {
                Motion(target.left.toFloat(), target.top.toFloat(), target.width().toFloat(), l)
            }
            if (motion.tx != target.left.toFloat()) { motion.tx = target.left.toFloat(); scope.ease(motion.x, motion.tx, ms) }
            if (motion.ty != target.top.toFloat()) { motion.ty = target.top.toFloat(); scope.ease(motion.y, motion.ty, ms) }
            if (motion.tw != target.width().toFloat()) { motion.tw = target.width().toFloat(); scope.ease(motion.width, motion.tw, ms) }
            if (motion.tl != l) { motion.tl = l; scope.ease(motion.largeness, l, ms) }
        }
        motions.keys.retainAll(targets.keys)

        // Live resize: the stretched tile, and the ones after it on its row pushed along.
        val stretchKey = state.stretchId?.let { "p:$it" }
        val travel = state.stretchTravel
        val stretchRow = stretchKey?.let { targets[it]?.top }
        val stretchIndex = placed.indexOfFirst { "p:" + it.tile.id == stretchKey }

        val shown = ArrayList<Pair<EditorItem, Rect>>(items.size)
        val shownIndex = ArrayList<Int>(items.size)
        items.forEachIndexed { i, item ->
            val motion = motions[item.key] ?: return@forEachIndexed
            var x = motion.x.value
            var w = motion.width.value
            if (stretchKey != null && item is EditorItem.Placed) {
                val index = placed.indexOf(item.placed)
                if (item.key == stretchKey) w += travel
                else if (index > stretchIndex && targets[item.key]?.top == stretchRow) x += travel
            }
            val top = motion.y.value.roundToInt()
            val left = x.roundToInt()
            val p = placeables[i] ?: measurables[i].measure(Constraints.fixed(w.roundToInt().coerceAtLeast(0), rowPx))
            placeables[i] = p
            shown += item to Rect(left, top, left + p.width, top + p.height)
            shownIndex += i
        }
        geometry.bounds = shown
        geometry.targets = targets
        geometry.arrangementBottom = arrangementBottom
        geometry.separators = separators
        if (borderBottom != arrangementBottom) borderBottom = arrangementBottom
        // Each break drawn against the first tile of its row as it is now, so it moves with them.
        val separatorsNow = separators.map { it.toFloat() }
        if (separatorYs != separatorsNow) separatorYs = separatorsNow

        layout(width, height) {
            shown.forEachIndexed { i, (item, rect) ->
                val p = placeables[shownIndex[i]] ?: return@forEachIndexed
                val dragged = item is EditorItem.Placed && item.placed.tile.id == state.dragId
                val dropping = item is EditorItem.Placed && item.placed.tile.id == state.droppingId
                if (dragged || dropping) {
                    val at = state.dragOrigin + state.dragDelta
                    p.placeWithLayer(at.x.roundToInt(), at.y.roundToInt(), zIndex = 1f) {
                        if (dropping) {
                            val f = state.dropProgress.value
                            alpha = 1f - f
                            val s = 1f + (DROP_END_SCALE - 1f) * f
                            scaleX = s
                            scaleY = s
                        }
                    }
                } else {
                    p.place(rect.left, rect.top)
                }
            }
        }
    }
}

/** Touch handling for the whole editor, which alone spans both sides of a tile's edge. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.editorGestures(
    state: TilePanelState,
    geometry: EditorGeometry,
    motions: Map<String, Motion>,
    view: View,
    scope: CoroutineScope,
) {
    val slop = viewConfiguration.touchSlop
    val longPress = viewConfiguration.longPressTimeoutMillis
    val reach = HANDLE_REACH.toPx()
    val gutter = CELL_INSET.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = down.position

        // The resize handle first: the selected tile's trailing edge, halfway down, claimed from
        // either side of the gutter and kept to the tile's own row.
        val selected = state.selectedId
        val selectedRect = selected?.let { id -> geometry.bounds.firstOrNull { it.first.key == "p:$id" }?.second }
        if (selected != null && selectedRect != null && state.dropProgress.isRunning.not() &&
            abs(start.y - selectedRect.exactCenterY()) <= selectedRect.height() / 2f &&
            abs(start.x - (selectedRect.right - gutter)) <= reach
        ) {
            down.consume()
            view.parent?.requestDisallowInterceptTouchEvent(true)
            val placed = state.placed.firstOrNull { it.tile.id == selected } ?: return@awaitEachGesture
            state.stretchStart = placed.size
            state.stretchId = selected
            state.stretchTravel = 0f
            var moved = false
            var released = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToUpIgnoreConsumed()) {
                        released = true
                        break
                    }
                    val dx = change.position.x - start.x
                    if (abs(dx) > slop) moved = true
                    // Only one direction means anything: a large tile can shrink, a small one grow.
                    state.stretchTravel = when (placed.size) {
                        TileSize.SMALL -> dx.coerceIn(0f, geometry.column)
                        TileSize.LARGE -> dx.coerceIn(-geometry.column, 0f)
                    }
                    change.consume()
                }
            } finally {
                endStretch(state, motions, geometry, scope, view, commit = released && moved, flip = released && !moved)
            }
            return@awaitEachGesture
        }

        val hit = geometry.bounds.firstOrNull { (_, r) -> r.contains(start.x.toInt(), start.y.toInt()) }
        val item = hit?.first
        val motion = item?.let { motions[it.key] }
        val press = hit?.let { PressInteraction.Press(start - Offset(it.second.left.toFloat(), it.second.top.toFloat())) }
        if (press != null) scope.launch { motion?.interaction?.emit(press) }
        fun release(cancelled: Boolean) {
            if (press != null) scope.launch {
                motion?.interaction?.emit(if (cancelled) PressInteraction.Cancel(press) else PressInteraction.Release(press))
            }
        }

        // Up, moved past the slop (a scroll, which the sheet takes), or still down at the long press.
        var up = false
        val decided = withTimeoutOrNull(longPress) {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                if (change.changedToUpIgnoreConsumed()) {
                    up = true
                    return@withTimeoutOrNull true
                }
                if ((change.position - start).getDistance() > slop || change.isConsumed) return@withTimeoutOrNull false
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (decided == false) {
            release(cancelled = true)
            return@awaitEachGesture
        }
        if (up) {
            release(cancelled = false)
            when (item) {
                is EditorItem.Placed -> state.select(if (state.selectedId == item.placed.tile.id) null else item.placed.tile.id)
                is EditorItem.Shelf -> if (item.tile.isAvailable() && state.placed.none { it.tile.id == item.tile.id }) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    state.add(item.tile)
                }
                else -> Unit
            }
            return@awaitEachGesture
        }

        // A long press: on an arrangement tile, it is picked up to be moved.
        if (item !is EditorItem.Placed) {
            // Anywhere else a long press is only a slow tap, as it was for a View.
            var lifted = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                    lifted = true
                    break
                }
            }
            release(cancelled = !lifted)
            if (lifted && item is EditorItem.Shelf && item.tile.isAvailable() &&
                state.placed.none { it.tile.id == item.tile.id }
            ) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                state.add(item.tile)
            }
            return@awaitEachGesture
        }
        release(cancelled = true)
        view.parent?.requestDisallowInterceptTouchEvent(true)
        val id = item.placed.tile.id
        state.reorderRecorded = false
        state.dragOrigin = Offset(hit.second.left.toFloat(), hit.second.top.toFloat())
        state.dragDelta = Offset.Zero
        state.dropOntoShelf = false
        state.dragId = id
        var dropped = false
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                    dropped = true
                    change.consume()
                    break
                }
                state.dragDelta = change.position - start
                change.consume()
                // Where the carried tile's centre is over: another arrangement slot, or the shelf.
                val size = hit.second
                val centre = state.dragOrigin + state.dragDelta + Offset(size.width() / 2f, size.height() / 2f)
                if (centre.y > geometry.arrangementBottom) {
                    state.dropOntoShelf = true
                    continue
                }
                state.dropOntoShelf = false
                val from = state.placed.indexOfFirst { it.tile.id == id }
                // Against where the layout puts the tiles, not where they are drawn on their way
                // there: a tile sliding out of the way would otherwise still be under the finger
                // and swap straight back.
                val to = state.placed.indexOfFirst { p ->
                    p.tile.id != id && geometry.targets["p:" + p.tile.id]?.contains(centre.x.toInt(), centre.y.toInt()) == true
                }
                if (from >= 0 && to >= 0) state.move(from, to)
            }
        } finally {
            finishDrag(state, motions, scope, view, dropped)
        }
    }
}

/** Lets go of a carried tile: onto the shelf it fades out where it is, otherwise it settles into its slot. */
private fun finishDrag(
    state: TilePanelState,
    motions: Map<String, Motion>,
    scope: CoroutineScope,
    view: View,
    dropped: Boolean,
) {
    val id = state.dragId ?: return
    val at = state.dragOrigin + state.dragDelta
    val shelf = dropped && state.dropOntoShelf
    val reordered = state.reorderRecorded
    state.dropOntoShelf = false
    state.reorderRecorded = false
    if (shelf) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (!reordered) state.snapshot()
        state.droppingId = id
        state.dragId = null
        scope.launch {
            state.dropProgress.snapTo(0f)
            state.dropProgress.animateTo(1f, tween(DROP_MS, easing = AccelerateDecelerate))
            state.motionMs = MOVE_MS
            state.placed.removeAll { it.tile.id == id }
            if (state.selectedId == id) state.selectedId = null
            state.droppingId = null
            state.dropProgress.snapTo(0f)
            state.save()
        }
        return
    }
    // From where the finger left it, back into its slot: put there first, then let go of it.
    scope.launch {
        motions["p:$id"]?.let { motion ->
            motion.tx = at.x
            motion.ty = at.y
            motion.x.snapTo(at.x)
            motion.y.snapTo(at.y)
        }
        state.motionMs = MOVE_MS
        state.dragId = null
        if (reordered) state.save()
    }
}

/**
 * Ends a live resize: settles on whichever size the finger is nearest — or, for a tap on the handle
 * ([flip]), the other one — and carries the tile there from wherever the stretch left it.
 */
private fun endStretch(
    state: TilePanelState,
    motions: Map<String, Motion>,
    geometry: EditorGeometry,
    scope: CoroutineScope,
    view: View,
    commit: Boolean,
    flip: Boolean,
) {
    val id = state.stretchId ?: return
    val start = state.stretchStart ?: return
    val travel = state.stretchTravel
    val column = geometry.column.coerceAtLeast(1f)
    val other = if (start == TileSize.SMALL) TileSize.LARGE else TileSize.SMALL
    val wanted = when {
        flip -> other
        commit && abs(travel) / column > 0.5f -> other
        else -> start
    }
    val ms = if (flip) TAP_RESIZE_MS else DRAG_SETTLE_MS
    val key = "p:$id"
    val index = state.placed.indexOfFirst { it.tile.id == id }
    val row = geometry.targets[key]?.top
    val pushed = state.placed.drop(index + 1).map { "p:" + it.tile.id }
        .filter { travel != 0f && geometry.targets[it]?.top == row }
    // Carry on from where the stretch has things: the tile at its stretched width and part-faded
    // label, its neighbours pushed along. Put there before the stretch is let go of, so no frame
    // shows them back where they started; the layout then eases them to where they belong.
    scope.launch {
        motions[key]?.let { motion ->
            val width = motion.width.value + travel
            val fraction = (abs(travel) / column).coerceIn(0f, 1f)
            val largeness = if (start == TileSize.SMALL) fraction else 1f - fraction
            motion.tw = width
            motion.tl = largeness
            motion.width.snapTo(width)
            motion.largeness.snapTo(largeness)
        }
        pushed.forEach { k ->
            motions[k]?.let { motion ->
                val x = motion.x.value + travel
                motion.tx = x
                motion.x.snapTo(x)
            }
        }
        state.stretchTravel = 0f
        state.stretchId = null
        state.stretchStart = null
        val changed = wanted != start
        if (changed) {
            state.snapshot()
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        state.resize(id, wanted, ms)
        if (changed) state.save()
    }
}

@Composable
private fun ShelfHeader(category: TileCategory) {
    val colors = LocalViewColors.current
    // Full strength: the layout this replaced asked for 0.66, but the fade that brought the editor
    // in always left its rows at 1, and that is how the headers have looked.
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 16.dp, end = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(category.icon), null, Modifier.padding(end = 6.dp).size(16.dp))
        Text(stringResource(category.label), style = viewText(Fonts.poppinsBold, 12.sp, colors.textPrimary))
    }
}

/** A tile of the arrangement in its cell, with the selection ring and resize handle when selected. */
@Composable
private fun PlacedCell(state: TilePanelState, placed: PlacedTile, motion: Motion?, shared: SharedTiles) {
    val tile = placed.tile
    val selected = state.selectedId == tile.id
    val on = remember(tile, state.tileVersion) { (tile as? QuickTile.Toggle)?.isOn() }
    val stateText = on?.let { stringResource(if (it) R.string.quick_tile_on else R.string.quick_tile_off) }
    val (background, foreground) = tileColors(lit = false)
    val density = LocalDensity.current
    val largeness = motion?.largeness?.value ?: if (placed.size == TileSize.LARGE) 1f else 0f
    val stretching = state.stretchId == tile.id
    val resizing = stretching || motion?.largeness?.isRunning == true || motion?.width?.isRunning == true
    val primary = themeColor(androidx.appcompat.R.attr.colorPrimary)
    Box(Modifier.fillMaxSize()) {
        val largeWidth = if (resizing) largeTileWidth(state, density) else null
        TileFace(
            tile, state.host,
            if (stretching) stretchLargeness(state) else largeness,
            TileLook(lit = false, dimmed = false, state = stateText),
            background, foreground, selected, largeWidth,
            Modifier
                .padding(CELL_INSET)
                .fillMaxSize()
                .sharedTile(shared, tile.id),
            inner = motion?.let { Modifier.indication(it.interaction, ripple()) } ?: Modifier,
        )
        if (selected) {
            // The resize pill, centred on the tile's trailing edge.
            Box(
                Modifier
                    .align(ViewCenterEnd)
                    .size(8.dp, 16.dp)
                    .background(primary, RoundedCornerShape(6.dp))
            )
        }
    }
}

/** How large the tile being stretched looks, from small (0) to large (1). */
private fun stretchLargeness(state: TilePanelState): Float {
    val start = state.stretchStart ?: return 1f
    val fraction = (abs(state.stretchTravel) / state.columnWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
    return if (start == TileSize.SMALL) fraction else 1f - fraction
}

/** A large tile's width: two columns, less the gutters. */
private fun largeTileWidth(state: TilePanelState, density: Density): Int = with(density) {
    (state.columnWidth * TileSize.LARGE.columns - (CELL_INSET * 2).toPx()).toInt()
}

@Composable
private fun ShelfCell(state: TilePanelState, tile: QuickTile, unplaced: Boolean, motion: Motion?) {
    val available = remember(tile) { tile.isAvailable() }
    val addable = unplaced && available
    val stateText = when {
        // Say why it cannot be added rather than leaving a greyed tile with no explanation.
        !available && tile.unavailableReason != null -> stringResource(tile.unavailableReason)
        // No state on a tile the user has not placed: "On" next to something that isn't on their
        // panel reads as a claim about the tile rather than the setting.
        addable && tile is QuickTile.Toggle -> stringResource(
            if (remember(tile, state.tileVersion) { tile.isOn() }) R.string.quick_tile_on else R.string.quick_tile_off
        )
        else -> null
    }
    val (background, foreground) = tileColors(lit = false)
    Box(Modifier.fillMaxSize()) {
        TileFace(
            tile, state.host, 1f,
            TileLook(lit = false, dimmed = !addable, state = stateText),
            background, foreground, selected = false, largeWidth = null,
            Modifier
                .padding(CELL_INSET)
                .fillMaxSize(),
            inner = if (addable && motion != null) Modifier.indication(motion.interaction, ripple()) else Modifier,
        )
        if (addable) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(24.dp)
                    .background(themeColor(androidx.appcompat.R.attr.colorPrimary), CircleShape)
                    .padding(4.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_add_24), null, Modifier.fillMaxSize(),
                    tint = themeColor(com.google.android.material.R.attr.colorOnPrimary),
                )
            }
        }
    }
}

/** Convenience for a panel whose tiles never need to reach back into the host sheet. */
fun tileHostOf(
    activity: androidx.fragment.app.FragmentActivity,
    dismiss: () -> Unit,
) = QuickTileHost(
    activity = activity,
    dismiss = dismiss,
    // Only the quick-settings panel owns the offline switch; nothing in another catalogue has one.
    setOfflineMode = { },
)
