package ani.dantotsu.download.manage

import ani.dantotsu.util.capContentWidth
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentDownloadQueueBinding
import ani.dantotsu.download.DownloadActivity
import ani.dantotsu.download.DownloadState
import ani.dantotsu.download.DownloadTracker
import ani.dantotsu.download.FailedDownloads
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The Queue tab: downloads under way and waiting, the waiting ones reorderable, then the failed ones. */
class DownloadQueuePage(private val activity: DownloadActivity) {
    private val binding = FragmentDownloadQueueBinding.inflate(activity.layoutInflater)

    /** The page's view, for the pager to show. */
    val view: View get() = binding.root
    private lateinit var adapter: DownloadQueueAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper
    private var dragging = false

    init {
        (view as? ViewGroup)?.capContentWidth()
        adapter = DownloadQueueAdapter(
            onCancel = { DownloadTracker.cancel(activity, it) },
            onStartDrag = { itemTouchHelper.startDrag(it) },
            onRetry = { FailedDownloads.retry(activity, it) },
            onOpen = { FailedDownloads.open(activity, it) },
            onDismiss = { FailedDownloads.forget(it.id) },
            onRetryAll = { FailedDownloads.retryAll(activity) },
            onClearFailed = { FailedDownloads.clear() },
        )
        binding.downloadQueueRecycler.layoutManager = LinearLayoutManager(activity)
        binding.downloadQueueRecycler.adapter = adapter

        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun isLongPressDragEnabled() = false

            override fun getDragDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                // Only not-yet-started (queued) items may be reordered.
                return if (adapter.isQueuedEntry(viewHolder.bindingAdapterPosition))
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN else 0
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                // Keep the drag inside the queued section (never past its header or in-progress).
                if (!adapter.isQueuedEntry(from) || !adapter.isQueuedEntry(to)) return false
                adapter.moveItem(from, to)
                return true
            }

            override fun onSelectedChanged(
                viewHolder: RecyclerView.ViewHolder?,
                actionState: Int
            ) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) dragging = true
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                dragging = false
                DownloadTracker.applyQueuedOrder(adapter.queuedIds())
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        }
        itemTouchHelper = ItemTouchHelper(callback)
        itemTouchHelper.attachToRecyclerView(binding.downloadQueueRecycler)

        binding.downloadQueueCancelAll.setSafeOnClickListener {
            activity.customAlertDialog().apply {
                setTitle(R.string.cancel_all_downloads)
                setMessage(R.string.cancel_all_downloads_confirm)
                setPosButton(R.string.yes) {
                    DownloadTracker.cancelAll(activity)
                }
                setNegButton(R.string.no)
            }.show()
        }

        activity.lifecycleScope.launch {
            combine(DownloadTracker.items, FailedDownloads.items) { list, failed ->
                list to failed
            }.collectLatest { (list, failed) ->
                if (dragging) return@collectLatest
                adapter.submit(list, failed)
                binding.downloadQueueEmpty.visibility =
                    if (list.isEmpty() && failed.isEmpty()) View.VISIBLE else View.GONE
                binding.downloadQueueCancelAllContainer.visibility =
                    if (list.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }
}
