package ani.dantotsu.media

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.databinding.ActivityMediaListViewBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.compose.AdapterBridge
import ani.dantotsu.ui.compose.ViewGridCells
import ani.dantotsu.ui.compose.ViewTheme
import ani.dantotsu.ui.compose.adapterItems
import ani.dantotsu.ui.compose.intoLeaf

/**
 * The frame of the screens that show one list of media or stacks (activity_media_list_view): the
 * bar with its filter chips, then a grid of an adapter's rows, with the spinner and the empty
 * state over it. Make it in onCreate once the bar is set up, then [show] an adapter.
 */
class MediaListFrame(activity: AppCompatActivity, val binding: ActivityMediaListViewBinding, fitBars: Boolean) {
    private class Shown(val bridge: AdapterBridge<*>, val columns: Int, val sidePadding: Dp)

    private var shown by mutableStateOf<Shown?>(null)
    private var gridState: LazyGridState? = null

    /** The adapter shown, if any. */
    var adapter: RecyclerView.Adapter<*>? = null
        private set

    /** Called with the last visible row each time the grid moves. */
    var onScrolled: ((lastVisible: Int) -> Unit)? = null

    init {
        // Moved out in onCreate, so code can set them up before composition runs.
        val header = binding.mediaListHeader.intoLeaf()
        val progress = binding.mediaListProgress.intoLeaf()
        val empty = binding.mediaListEmptyFrame.intoLeaf()
        activity.setContentView(ComposeView(activity).apply {
            setContent { ViewTheme { Screen(header, progress, empty, fitBars) } }
        })
    }

    /**
     * Shows [adapter]'s rows in [columns] columns, inset by [sidePadding] either side, from the
     * top, as a new adapter and layout manager did; null takes the list away.
     */
    @Suppress("UNCHECKED_CAST")
    fun show(adapter: RecyclerView.Adapter<*>?, columns: Int, sidePadding: Dp = 20.dp) {
        this.adapter = adapter
        shown = (adapter as RecyclerView.Adapter<RecyclerView.ViewHolder>?)
            ?.let { Shown(AdapterBridge(it), columns.coerceAtLeast(1), sidePadding) }
    }

    /** Scrolls smoothly back to the top, from no more than ten rows away. */
    suspend fun scrollToTop() {
        val state = gridState ?: return
        if (state.firstVisibleItemIndex > 10) state.scrollToItem(10)
        state.animateScrollToItem(0)
    }

    @Composable
    private fun Screen(header: View, progress: View, empty: View, fitBars: Boolean) {
        val density = LocalDensity.current
        val bars = if (fitBars) Modifier.padding(
            top = with(density) { statusBarHeight.toDp() },
            bottom = with(density) { navBarHeight.toDp() },
        ) else Modifier
        Column(Modifier.fillMaxSize().then(bars)) {
            AndroidView({ header }, Modifier.fillMaxWidth())
            Box(Modifier.weight(1f).fillMaxWidth()) {
                shown?.let { shown ->
                    key(shown) {
                        val state = rememberLazyGridState()
                        gridState = state
                        LaunchedEffect(state) {
                            snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
                                .collect { last -> if (last != null) onScrolled?.invoke(last) }
                        }
                        LazyVerticalGrid(
                            columns = ViewGridCells(shown.columns),
                            modifier = Modifier.fillMaxSize().padding(horizontal = shown.sidePadding),
                            state = state,
                        ) {
                            adapterItems(shown.bridge, key = { it })
                        }
                    }
                }
                AndroidView({ progress }, Modifier.align(Alignment.Center))
                AndroidView({ empty }, Modifier.fillMaxSize())
            }
        }
    }
}
