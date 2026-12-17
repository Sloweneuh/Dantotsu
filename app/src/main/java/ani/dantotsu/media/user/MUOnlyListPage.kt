package ani.dantotsu.media.user

import ani.dantotsu.media.listColumns
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import ani.dantotsu.ui.compose.PageLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import ani.dantotsu.connections.mangaupdates.MUMediaAdapter
import ani.dantotsu.home.MergedReadingAdapter
import ani.dantotsu.connections.mangaupdates.toMedia
import ani.dantotsu.databinding.FragmentListBinding
import ani.dantotsu.media.MediaRandomDialogFragment

/**
 * A tab fragment that shows MangaUpdates list entries.
 * When [listKey] is null, shows all entries combined.
 * When [listKey] is set, shows only entries from that specific list key ("Separate" custom lists).
 * One of [ListActivity]'s tabs; was a fragment.
 */
class MUOnlyListPage(
    private val activity: AppCompatActivity,
    private val listKey: String?,
) : UserListPage {
    private val lifecycle = PageLifecycle(activity)
    private val binding = FragmentListBinding.inflate(activity.layoutInflater)
    override val view: View get() = binding.root
    private var currentItems: List<ani.dantotsu.connections.mangaupdates.MUMedia> = emptyList()

    init {
        val model = ViewModelProvider(activity)[ListViewModel::class.java]
        val screenWidth = activity.resources.displayMetrics.run { widthPixels / density }

        var currentGrid = model.grid.value ?: false
        currentItems = run {
            val muMap = model.getFilteredMuLists().value
            if (listKey != null) muMap?.get(listKey) ?: emptyList()
            else muMap?.values?.flatten() ?: emptyList()
        }

        fun update() {
            val spanCount = if (currentGrid) (screenWidth / 120f).toInt() else listColumns(activity)
            binding.listRecyclerView.layoutManager = GridLayoutManager(activity, spanCount)
            val density = activity.resources.displayMetrics.density
            val basePad = (8 * density).toInt()
            if (currentGrid) {
                // The compact card ([MediaCardHolder]) sits with -16dp side margins; compensate with
                // extra left padding so the first column aligns with other tabs.
                val extraPad = (16 * density).toInt()
                binding.listRecyclerView.setPadding(basePad + extraPad, basePad, basePad, basePad)
                binding.listRecyclerView.adapter = MUMediaAdapter(currentItems, matchParent = false)
            } else {
                binding.listRecyclerView.setPadding(basePad, basePad, basePad, basePad)
                binding.listRecyclerView.adapter = MergedReadingAdapter(currentItems.map { it as Any }, 1, true)
            }
        }

        model.getFilteredMuLists().observe(lifecycle) { muMap ->
            currentItems = if (listKey != null)
                muMap?.get(listKey) ?: emptyList()
            else
                muMap?.values?.flatten() ?: emptyList()
            update()
        }

        model.grid.observe(lifecycle) { grid ->
            currentGrid = grid
            update()
        }
    }

    override fun dispose() = lifecycle.destroy()

    override fun scrollToTop() {
        binding.listRecyclerView.scrollToPosition(10)
        binding.listRecyclerView.smoothScrollToPosition(0)
    }

    override fun randomOptionClick() {
        val combined = ArrayList(currentItems.map { it.toMedia() })
        if (combined.isNotEmpty()) {
            MediaRandomDialogFragment.newInstance(combined)
                .show(activity.supportFragmentManager, "random")
        }
    }

}
