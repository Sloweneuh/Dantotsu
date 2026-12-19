package ani.dantotsu.ui.compose

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.R
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.openSettingsSheet
import ani.dantotsu.statusBarHeight
import com.xwray.groupie.GroupieViewHolder
import com.xwray.groupie.Item

/**
 * What a [ListScreen] shows besides its rows: [title], a spinner over everything while [loading],
 * the [emptyText] in place of the list, and a spinner under it while [loadingMore].
 */
class ListScreenState(title: String = "") {
    var title by mutableStateOf(title)
    var loading by mutableStateOf(true)
    var emptyText by mutableStateOf<String?>(null)
    var loadingMore by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
}

/** Centred down as a FrameLayout centres: the odd pixel left over goes below. */
private val CenterStart = Alignment { size, space, _ -> IntOffset(0, (space.height - size.height) / 2) }
private val CenterEnd = Alignment { size, space, _ ->
    IntOffset(space.width - size.width, (space.height - size.height) / 2)
}

/**
 * The simple list screens' frame (followers, reviews, watch order, news): a back arrow (long-press
 * for settings) and title, with an optional control at the end, over a list pulled down to refresh
 * that asks for more at its end.
 *
 * @param columns the rows' columns; one for a plain list.
 * @param onRefresh what a pull does; none, and the list can't be pulled.
 * @param onEndReached called once the end of the list is in view and it can go no further.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ListScreen(
    state: ListScreenState,
    onBack: () -> Unit,
    columns: Int = 1,
    gridState: LazyGridState = rememberLazyGridState(),
    endControl: (@Composable BoxScope.() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onEndReached: (() -> Unit)? = null,
    rows: LazyGridScope.() -> Unit,
) {
    val density = LocalDensity.current
    // The spinner, as the old layout's first child at full height, pushes all else off the screen.
    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Spinner()
        }
        return
    }
    val colors = LocalViewColors.current
    val view = LocalView.current
    if (onEndReached != null) LaunchedEffect(gridState) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            last != null && last == gridState.layoutInfo.totalItemsCount - 1 && !gridState.canScrollForward
        }.collect { atEnd -> if (atEnd) onEndReached() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = with(density) { navBarHeight.toDp() })
    ) {
        Box(
            Modifier
                .padding(top = with(density) { statusBarHeight.toDp() })
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                Modifier
                    .align(CenterStart)
                    .padding(start = 12.dp)
                    .size(24.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onLongClick = {
                            val activity = view.context as? FragmentActivity ?: return@combinedClickable
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            activity.openSettingsSheet()
                        },
                        onClick = onBack,
                    ),
                tint = colors.onBackground,
            )
            Box(Modifier.padding(start = 44.dp).height(48.dp)) {
                Text(
                    state.title,
                    modifier = Modifier.align(CenterStart),
                    style = viewText(Fonts.poppinsBold, 18.sp, colors.onBackground),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (endControl != null) Box(
                Modifier
                    .align(CenterEnd)
                    .padding(end = 8.dp),
                content = endControl,
            )
        }
        val empty = state.emptyText
        if (empty != null) {
            ListEmptyState(empty, Modifier.weight(1f).fillMaxWidth())
        } else {
            val pull = rememberPullToRefreshState()
            val list = @Composable {
                LazyVerticalGrid(
                    ViewGridCells(columns),
                    Modifier
                        .fillMaxSize()
                        .verticalFadingEdges(gridState),
                    state = gridState,
                    content = rows,
                )
            }
            val listModifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
            if (onRefresh != null) PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                state = pull,
                modifier = listModifier,
                // SwipeRefreshLayout's: a light disc with a black arrow.
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pull,
                        isRefreshing = state.refreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = Color(0xFFFAFAFA),
                        color = Color.Black,
                    )
                },
            ) { list() }
            else Box(listModifier) { list() }
        }
        if (state.loadingMore) {
            Spinner(
                Modifier
                    .fillMaxWidth()
                    .wrapContentWidth()
                    .padding(bottom = 32.dp),
            )
        }
    }
}

/**
 * The grid/list switch for [ListScreen]'s end control, showing the view it is in. A change spins
 * the old icon away and the new one in, as [ani.dantotsu.others.setViewModeIcon] does a View's.
 */
@Composable
fun ViewModeToggle(showingGrid: Boolean, onClick: () -> Unit) {
    var shownGrid by remember { mutableStateOf(showingGrid) }
    val turn = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(showingGrid) {
        if (showingGrid == shownGrid) return@LaunchedEffect
        coroutineScope {
            launch { turn.animateTo(90f, tween(110, easing = Accelerate)) }
            launch { scale.animateTo(0.4f, tween(110, easing = Accelerate)) }
            launch { alpha.animateTo(0f, tween(110, easing = LinearEasing)) }
        }
        shownGrid = showingGrid
        turn.snapTo(-90f)
        coroutineScope {
            launch { turn.animateTo(0f, tween(220, easing = Overshoot)) }
            launch { scale.animateTo(1f, tween(220, easing = Overshoot)) }
            launch { alpha.animateTo(1f, tween(220, easing = LinearEasing)) }
        }
    }
    val label = stringResource(if (shownGrid) R.string.cd_grid_view else R.string.cd_list_view)
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = ViewCenterAlignment,
    ) {
        Icon(
            painterResource(if (shownGrid) R.drawable.ic_round_grid_view_24 else R.drawable.ic_round_view_list_24),
            null,
            Modifier.size(24.dp).graphicsLayer {
                rotationZ = turn.value
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            },
            tint = LocalViewColors.current.onBackground,
        )
    }
}

/** AccelerateInterpolator's t². */
private val Accelerate = Easing { it * it }

/** OvershootInterpolator(2). */
private val Overshoot = Easing { x ->
    val t = x - 1f
    t * t * (3f * t + 2f) + 1f
}

/** A Groupie item drawn as a row of a lazy list or grid: its layout, bound by the item. */
@Composable
fun GroupieRow(item: Item<*>, modifier: Modifier = Modifier) {
    if (item is ComposeItem) {
        Box(modifier.fillMaxWidth()) { item.Content() }
        return
    }
    val holder = remember { arrayOfNulls<GroupieViewHolder>(1) }
    AndroidView(
        // A frame, so the row's margins hold; the row inside is made for the item's layout, and
        // made again when a reused frame meets an item of another.
        factory = { context -> FrameLayout(context) },
        update = { frame ->
            @Suppress("UNCHECKED_CAST")
            val typed = item as Item<GroupieViewHolder>
            if (holder[0] == null || frame.getTag(R.id.groupie_layout) != item.layout) {
                frame.removeAllViews()
                val view = LayoutInflater.from(frame.context).inflate(item.layout, frame, false)
                frame.addView(view)
                holder[0] = typed.createViewHolder(view)
                frame.setTag(R.id.groupie_layout, item.layout)
                frame.setTag(R.id.groupie_bound, null)
            }
            if (frame.getTag(R.id.groupie_bound) !== item) {
                frame.setTag(R.id.groupie_bound, item)
                typed.bind(holder[0]!!, 0, emptyList(), null, null)
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * A row inflated from [layout] and handed to [bind] once per [item], as a RecyclerView adapter's
 * holder would be. A reused frame of another layout is inflated again.
 */
@Composable
fun LayoutRow(layout: Int, item: Any, modifier: Modifier = Modifier, bind: (View) -> Unit) {
    AndroidView(
        factory = { context -> FrameLayout(context) },
        update = { frame ->
            if (frame.getTag(R.id.groupie_layout) != layout) {
                frame.removeAllViews()
                frame.addView(LayoutInflater.from(frame.context).inflate(layout, frame, false))
                frame.setTag(R.id.groupie_layout, layout)
                frame.setTag(R.id.groupie_bound, null)
            }
            if (frame.getTag(R.id.groupie_bound) !== item) {
                frame.setTag(R.id.groupie_bound, item)
                bind(frame.getChildAt(0))
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}
