package ani.dantotsu.ui.compose

import android.widget.FrameLayout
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

/** Row [position] of [bridge]'s adapter, made by its onCreateViewHolder and bound as RecyclerView would. */
@Composable
fun AdapterRow(bridge: AdapterBridge<*>, position: Int, modifier: Modifier = Modifier) {
    val version = bridge.version
    AndroidView(
        // A frame, so the row's margins hold. A reused frame keeps its holder while the adapter
        // and view type match, as RecyclerView's pool would.
        factory = { context -> FrameLayout(context) },
        update = { frame -> bindRow(frame, bridge, position, version) },
        modifier = modifier.fillMaxWidth(),
    )
}

private fun <VH : RecyclerView.ViewHolder> bindRow(
    frame: FrameLayout,
    bridge: AdapterBridge<VH>,
    position: Int,
    version: Int,
) {
    val adapter = bridge.adapter
    if (position >= adapter.itemCount) return
    val type = adapter.getItemViewType(position)
    @Suppress("UNCHECKED_CAST")
    var holder = (frame.getTag(R.id.adapter_holder) as? Pair<*, *>)
        ?.takeIf { it.first === adapter }?.second as VH?
    if (holder == null || holder.itemViewType != type) {
        frame.removeAllViews()
        holder = adapter.createViewHolder(frame, type)
        frame.addView(holder.itemView)
        frame.setTag(R.id.adapter_holder, adapter to holder)
        frame.setTag(R.id.adapter_bound, null)
    }
    val bound = Triple(adapter, position, version)
    if (frame.getTag(R.id.adapter_bound) != bound) {
        frame.setTag(R.id.adapter_bound, bound)
        // bindViewHolder, not onBindViewHolder: it records the position layoutPosition gives back.
        adapter.bindViewHolder(holder, position)
    }
}

/**
 * The holder's position in its adapter: `bindingAdapterPosition` inside a RecyclerView, and
 * outside one (an [AdapterBridge] row) the position it was last bound at.
 */
val RecyclerView.ViewHolder.itemPosition: Int
    get() = if (itemView.parent is RecyclerView) bindingAdapterPosition else layoutPosition
