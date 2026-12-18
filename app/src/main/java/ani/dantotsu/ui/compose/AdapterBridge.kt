package ani.dantotsu.ui.compose

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.offset
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R

/**
 * A RecyclerView adapter's rows, shown in a Compose lazy list or grid one View leaf per row, so a
 * screen can leave RecyclerView before its adapters are rewritten. The bridge follows the
 * adapter's notify calls: [count] for the rows there are, [version] to bind them again.
 *
 * A holder made here sits in no RecyclerView, so its `bindingAdapterPosition` is always
 * NO_POSITION: holders shown through a bridge take their position from [itemPosition].
 */
class AdapterBridge<VH : RecyclerView.ViewHolder>(val adapter: RecyclerView.Adapter<VH>) {
    var count by mutableIntStateOf(adapter.itemCount)
        private set
    var version by mutableIntStateOf(0)
        private set

    init {
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = rebind()
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = rebind()
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) = rebind()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = rebind()
            override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = rebind()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                // Rows added at the end leave the ones shown where they were: no need to bind
                // those again (and reload their images).
                if (positionStart >= count) count = adapter.itemCount else rebind()
            }
        })
    }

    private fun rebind() {
        count = adapter.itemCount
        version++
    }
}

/** [AdapterBridge]'s rows as grid items, each [span] wide (one cell when none is given). */
fun LazyGridScope.adapterItems(
    bridge: AdapterBridge<*>,
    key: ((Int) -> Any)? = null,
    span: (LazyGridItemSpanScope.(Int) -> GridItemSpan)? = null,
) {
    items(bridge.count, key = key, span = span) { position ->
        AdapterRow(bridge, position, Modifier.then(viewItemAnimation()))
    }
}

/** [AdapterBridge]'s rows as items of a lazy list or row, e.g. a horizontal RecyclerView's. */
fun LazyListScope.adapterItems(
    bridge: AdapterBridge<*>,
    key: ((Int) -> Any)? = null,
    itemModifier: @Composable (Int) -> Modifier = { Modifier },
) {
    items(bridge.count, key = key) { position ->
        AdapterRow(bridge, position, itemModifier(position))
    }
}

/**
 * A holder whose row is drawn by Compose. Inside a RecyclerView it draws into its own ComposeView;
 * an [AdapterBridge] sets [inCompose] and calls [Row] in its place, so the row joins the screen's
 * composition instead of nesting a second one inside a View leaf. A nested one gets touches only:
 * mouse hover, clicks and wheel turns don't reach it whole.
 */
interface ComposeRowHolder {
    var inCompose: Boolean

    @Composable
    fun Row()
}

/** Row [position] of [bridge]'s adapter, made by its onCreateViewHolder and bound as RecyclerView would. */
@Composable
fun AdapterRow(bridge: AdapterBridge<*>, position: Int, modifier: Modifier = Modifier) {
    ComposeOrViewRow(bridge, position, modifier)
}

@Composable
private fun <VH : RecyclerView.ViewHolder> ComposeOrViewRow(bridge: AdapterBridge<VH>, position: Int, modifier: Modifier) {
    val version = bridge.version
    val adapter = bridge.adapter
    if (position >= adapter.itemCount) return
    val type = adapter.getItemViewType(position)
    val context = LocalContext.current
    // Made once per adapter and view type, as RecyclerView's pool would hand it back.
    val holder = remember(adapter, type) { adapter.createViewHolder(FrameLayout(context), type) }
    if (holder is ComposeRowHolder) {
        holder.inCompose = true
        // Bound during composition, so the row has its content in this same frame.
        remember(holder, position, version) { adapter.bindViewHolder(holder, position) }
        val params = holder.itemView.layoutParams as? ViewGroup.MarginLayoutParams
        Box(modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .viewMargins(params)
                    .then(if (params?.width == ViewGroup.LayoutParams.MATCH_PARENT) Modifier.fillMaxWidth() else Modifier)
            ) { holder.Row() }
        }
        return
    }
    key(holder) {
        AndroidView(
            // A frame, so the row's margins hold.
            factory = { frameContext ->
                FrameLayout(frameContext).apply {
                    (holder.itemView.parent as? ViewGroup)?.removeView(holder.itemView)
                    addView(holder.itemView)
                }
            },
            update = { frame ->
                val bound = Triple(adapter, position, version)
                if (frame.getTag(R.id.adapter_bound) != bound) {
                    frame.setTag(R.id.adapter_bound, bound)
                    // bindViewHolder, not onBindViewHolder: it records the position layoutPosition gives back.
                    adapter.bindViewHolder(holder, position)
                }
            },
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/** A View's margins (negative ones too, which widen it past its slot), as its FrameLayout gave them. */
private fun Modifier.viewMargins(params: ViewGroup.MarginLayoutParams?): Modifier {
    if (params == null) return this
    return layout { measurable, constraints ->
        val horizontal = params.marginStart + params.marginEnd
        val vertical = params.topMargin + params.bottomMargin
        val placeable = measurable.measure(constraints.offset(-horizontal, -vertical))
        layout(
            (placeable.width + horizontal).coerceIn(constraints.minWidth, constraints.maxWidth),
            (placeable.height + vertical).coerceIn(constraints.minHeight, constraints.maxHeight),
        ) { placeable.placeRelative(params.marginStart, params.topMargin) }
    }
}

/**
 * The holder's position in its adapter: `bindingAdapterPosition` inside a RecyclerView, and
 * outside one (an [AdapterBridge] row) the position it was last bound at.
 */
val RecyclerView.ViewHolder.itemPosition: Int
    get() = if (itemView.parent is RecyclerView) bindingAdapterPosition else layoutPosition
