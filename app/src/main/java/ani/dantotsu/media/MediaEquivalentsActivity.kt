package ani.dantotsu.media

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.graphics.Color
import android.view.Window
import androidx.cardview.widget.CardView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mangaupdates.AniListQuickSearchDialogFragment
import ani.dantotsu.connections.mangaupdates.MUMedia
import ani.dantotsu.connections.mangaupdates.MangaUpdates
import ani.dantotsu.connections.mangaupdates.isMuNovelType
import ani.dantotsu.connections.mangaupdates.MUDetailsCache
import ani.dantotsu.databinding.ActivityMediaEquivalentsBinding
import ani.dantotsu.loadImage
import ani.dantotsu.initActivity
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.settings.enableSettingsLongPress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bumptech.glide.Glide
import java.util.Locale

class MediaEquivalentsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMediaEquivalentsBinding
    private lateinit var adapter: EquivalentAdapter

    companion object {
        var passedMuMedia: ArrayList<MUMedia>? = null
    }

    data class EquivalentItem(
        val mu: MUMedia,
        var matchedTitle: String? = null,
        var matchedAniCoverUrl: String? = null,
        var matchedAniId: Int? = null,
        var matchedAniType: String? = null // "anime" or "manga"
    )

    private lateinit var recycler: RecyclerView
    private val items = mutableListOf<EquivalentItem>()

    /** Set once any row has been converted, so the list behind this screen is refreshed on exit. */
    private var converted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        // Before initActivity: it reads the window's decor view, which installs its content, and a
        // window feature can't be requested after that.
        val immersive = PrefManager.getVal<Boolean>(PrefName.ImmersiveMode)
        if (immersive) requestWindowFeature(Window.FEATURE_NO_TITLE)
        initActivity(this)
        // Inflate binding early so we can adjust window features before adding content
        binding = ActivityMediaEquivalentsBinding.inflate(layoutInflater)

        // Standard CoordinatorLayout/AppBar behavior used; no manual top padding applied.

        // back button
        binding.root.findViewById<View?>(R.id.back)?.apply {
            setOnClickListener { finish() }
            enableSettingsLongPress()
        }

        // Tapping the title scrolls the results back to the top.
        binding.listTitle.setOnClickListener {
            binding.equivalentsRecyclerView.scrollToPosition(10)
            binding.equivalentsRecyclerView.smoothScrollToPosition(0)
        }

        // If immersive mode is enabled, ensure appbar isn't under the status bar
        if (!immersive) {
            this.window.statusBarColor =
                ContextCompat.getColor(this, R.color.nav_bg_inv)
            binding.root.fitsSystemWindows = true

        } else {
            binding.root.fitsSystemWindows = false
            hideSystemBarsExtendView()
            binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = statusBarHeight
            }
        }

        // Now set the activity content view
        setContentView(binding.root)

        adapter = EquivalentAdapter(items)
        recycler = binding.equivalentsRecyclerView
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        val passed = passedMuMedia
        passedMuMedia = null
        if (passed != null) {
            search(passed)
            return
        }
        // Opened from the toolbox rather than a list screen: the whole MangaUpdates library, read
        // here. A series filed in a custom list as well as a standard one is searched once.
        binding.equivalentsSearchProgress.isIndeterminate = true
        binding.equivalentsSearchProgress.show()
        lifecycleScope.launch {
            val lists = withContext(Dispatchers.IO) {
                runCatching { MangaUpdates.getAllUserLists() }
                    .onFailure { Logger.log(it) }.getOrNull()
            }
            if (lists == null) {
                toast(getString(R.string.tool_results_failed))
                binding.equivalentsSearchProgress.hide()
                return@launch
            }
            binding.equivalentsSearchProgress.hide()
            binding.equivalentsSearchProgress.isIndeterminate = false
            search(lists.values.flatten().distinctBy { it.id })
        }
    }

    /** Looks up an AniList equivalent for each of [muList], filling the rows in as they resolve. */
    private fun search(muList: List<MUMedia>) {
        for (m in muList) items.add(EquivalentItem(m))
        adapter.notifyDataSetChanged()

        binding.equivalentsSearchProgress.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        binding.equivalentsSearchProgress.max = items.size.coerceAtLeast(1)
        binding.equivalentsSearchProgress.progress = 0

        // Prefetch MU details (covers) for items that lack a coverUrl
        val idsToFetch = items.mapNotNull { item -> item.mu.id.takeIf { item.mu.coverUrl.isNullOrBlank() } }
        if (idsToFetch.isNotEmpty()) {
            MUDetailsCache.prefetch(lifecycleScope, idsToFetch) { id ->
                // find all positions with this MU id and refresh them
                val positions = items.mapIndexedNotNull { idx, it -> if (it.mu.id == id) idx else null }
                positions.forEach { pos -> runOnUiThread { adapter.notifyItemChanged(pos) } }
            }
        }

        // Launch searches for each entry
        items.forEachIndexed { idx, it ->
            lifecycleScope.launch {
                try {
                    // Resolve the AniList equivalent of this MangaUpdates series through MangaBaka's
                    // cross-source mapping. Comick was once a fallback, but whatever it links
                    // MangaBaka almost always has too, and its paced search made the screen crawl.
                    val mbAniId = withContext(Dispatchers.IO) {
                        ani.dantotsu.connections.mangabaka.MangaBakaApi.getAnilistIdFromMangaUpdates(it.mu.id)
                    }
                    val usedAni = mbAniId?.let { id ->
                        try {
                            withContext(Dispatchers.IO) { Anilist.query.getMedia(id, false) }
                        } catch (_: Exception) { null }
                    }

                    if (usedAni != null) {
                        it.matchedTitle = usedAni.userPreferredName.ifBlank { usedAni.mainName() }
                        it.matchedAniCoverUrl = usedAni.cover
                        it.matchedAniId = usedAni.id
                        it.matchedAniType = if (usedAni.anime != null) "anime" else "manga"
                    } else {
                        it.matchedTitle = getString(R.string.no_anilist_id_found)
                        it.matchedAniCoverUrl = null
                        it.matchedAniId = null
                        it.matchedAniType = null
                    }
                } catch (_: Exception) {
                    if (it.matchedTitle == null) it.matchedTitle = getString(R.string.no_anilist_id_found)
                }
                // Float entries with a found equivalent to the top as they resolve (even late ones).
                val from = items.indexOf(it)
                if (from < 0) {
                    checkAllSearchesComplete()
                    return@launch
                }
                if (it.matchedAniId != null && from > 0) {
                    items.removeAt(from)
                    items.add(0, it)
                    adapter.notifyItemMoved(from, 0)
                    adapter.notifyItemChanged(0)
                    // Keep the moved item on screen only if the user is already at the top;
                    // don't yank them back up if they've scrolled down.
                    val lm = recycler.layoutManager as? LinearLayoutManager
                    if (lm != null && lm.findFirstCompletelyVisibleItemPosition() <= 0) {
                        recycler.scrollToPosition(0)
                    }
                } else {
                    adapter.notifyItemChanged(from)
                }
                checkAllSearchesComplete()
            }
        }
    }

    override fun finish() {
        // A conversion moves the entry off MangaUpdates and onto AniList, so the list screen that
        // opened this one is stale. Refresh on the way out rather than after every row, so a run
        // of conversions costs one reload instead of one each.
        if (converted) Refresh.all()
        super.finish()
    }

    /** Fills the searching indicator by how many entries have resolved; hides it when all have. */
    private fun checkAllSearchesComplete() {
        val done = items.count { it.matchedTitle != null }
        binding.equivalentsSearchProgress.setProgressCompat(done, true)
        if (done < items.size) return
        binding.equivalentsSearchProgress.hide()
    }

    private fun buildQuickCandidates(mu: MUMedia): List<String> {
        val list = mutableListOf<String>()
        fun add(value: String?) {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
            list.add(v)
        }

        add(mu.title)
        MangaUpdates.synonymsCache[mu.id].orEmpty().forEach { add(it) }
        return list.distinctBy { it.lowercase(Locale.ROOT) }
    }

    private inner class EquivalentAdapter(private val list: List<EquivalentItem>) : RecyclerView.Adapter<EquivalentAdapter.VH>() {
        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val muCover: ImageView = view.findViewById(R.id.muCover)
            val muCoverCard: CardView = view.findViewById(R.id.muCoverCard)
            val muTitle: TextView = view.findViewById(R.id.muTitle)
            val matchCover: ImageView = view.findViewById(R.id.matchCover)
            val matchCoverCard: CardView = view.findViewById(R.id.matchCoverCard)
            val matchTitle: TextView = view.findViewById(R.id.matchTitle)
            val convertButton: View = view.findViewById(R.id.convertButton)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_equivalent_pair, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = list[position]
            holder.muTitle.text = item.mu.title ?: ""
            // MU side: open MUMediaDetailsActivity when clicked
            val ctx = holder.itemView.context
            holder.muCoverCard.isClickable = true
            holder.muCoverCard.setOnClickListener {
                try {
                    val intent = android.content.Intent(ctx, ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity::class.java)
                    intent.putExtra("muMedia", item.mu as java.io.Serializable)
                    ctx.startActivity(intent)
                } catch (e: Exception) { Logger.log(e) }
            }
            holder.muTitle.isClickable = true
            holder.muTitle.setOnClickListener {
                try {
                    val intent = android.content.Intent(ctx, ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity::class.java)
                    intent.putExtra("muMedia", item.mu as java.io.Serializable)
                    ctx.startActivity(intent)
                } catch (e: Exception) { Logger.log(e) }
            }
            val muCoverUrl = item.mu.coverUrl ?: MUDetailsCache.get(item.mu.id)?.coverUrl
            if (muCoverUrl.isNullOrBlank()) {
                Logger.log("MediaEquivalents: MU cover missing for id=${item.mu.id}; item.coverUrl=${item.mu.coverUrl}")
            }
            if (!muCoverUrl.isNullOrBlank()) {
                holder.muCoverCard.setCardBackgroundColor(Color.TRANSPARENT)
                // load via helper
                holder.muCover.scaleType = ImageView.ScaleType.CENTER_CROP
                Glide.with(holder.muCover.context).clear(holder.muCover)
                holder.muCover.loadImage(muCoverUrl)
            } else {
                // ensure no stale image remains and show empty card background
                Glide.with(holder.muCover.context).clear(holder.muCover)
                holder.muCover.setImageDrawable(null)
                holder.muCoverCard.setCardBackgroundColor(holder.muCover.context.getThemeColor(com.google.android.material.R.attr.colorSurface))
            }

            if (item.matchedTitle == null) {
                // placeholder (searching): gray card with centered search icon
                holder.matchTitle.text = getString(R.string.searching)
                Glide.with(holder.matchCover.context).clear(holder.matchCover)
                holder.matchCover.scaleType = ImageView.ScaleType.CENTER_INSIDE
                holder.matchCover.setImageResource(R.drawable.ic_round_image_search_24)
                holder.matchCover.imageTintList = android.content.res.ColorStateList.valueOf(
                    getThemeColor(com.google.android.material.R.attr.colorOutline)
                )
                holder.matchCoverCard.setCardBackgroundColor(getThemeColor(com.google.android.material.R.attr.colorSurface))
                // Tapping the placeholder starts a quick search for a match.
                holder.matchCoverCard.isClickable = true
                holder.matchCoverCard.setOnClickListener { startQuickSearch(item, holder.bindingAdapterPosition) }
                holder.matchTitle.isClickable = false
                holder.matchTitle.setOnClickListener(null)
            } else {
                holder.matchTitle.text = item.matchedTitle
                // Make title and cover clickable when we have an AniList id
                val aniId = item.matchedAniId
                if (aniId != null) {
                    // Open MediaDetailsActivity for matched AniList media
                    holder.matchCoverCard.isClickable = true
                    holder.matchCoverCard.setOnClickListener {
                        try {
                            val i = android.content.Intent(ctx, ani.dantotsu.media.MediaDetailsActivity::class.java)
                            i.putExtra("mediaId", aniId)
                            ctx.startActivity(i)
                        } catch (e: Exception) { Logger.log(e) }
                    }
                    holder.matchTitle.isClickable = true
                    holder.matchTitle.setOnClickListener {
                        try {
                            val i = android.content.Intent(ctx, ani.dantotsu.media.MediaDetailsActivity::class.java)
                            i.putExtra("mediaId", aniId)
                            ctx.startActivity(i)
                        } catch (e: Exception) { Logger.log(e) }
                    }
                } else {
                    // No AniList match: tapping the placeholder cover starts a quick search.
                    holder.matchCoverCard.isClickable = true
                    holder.matchCoverCard.setOnClickListener { startQuickSearch(item, holder.bindingAdapterPosition) }
                    holder.matchTitle.isClickable = false
                    holder.matchTitle.setOnClickListener(null)
                }
                val aniCover = item.matchedAniCoverUrl
                when {
                    !aniCover.isNullOrBlank() -> {
                        // real AniList cover: clear card background and show image cropped
                        holder.matchCoverCard.setCardBackgroundColor(Color.TRANSPARENT)
                        holder.matchCover.imageTintList = null
                        holder.matchCover.scaleType = ImageView.ScaleType.CENTER_CROP
                        Glide.with(holder.matchCover.context).clear(holder.matchCover)
                        holder.matchCover.loadImage(aniCover)
                    }
                    else -> {
                        // No AniList match: gray card with the AniList search icon (tap to quick-search)
                        Glide.with(holder.matchCover.context).clear(holder.matchCover)
                        holder.matchCover.scaleType = ImageView.ScaleType.CENTER_INSIDE
                        holder.matchCover.setImageResource(R.drawable.ic_anilist_search)
                        holder.matchCover.imageTintList = android.content.res.ColorStateList.valueOf(
                            getThemeColor(com.google.android.material.R.attr.colorOutline)
                        )
                        holder.matchCoverCard.setCardBackgroundColor(getThemeColor(com.google.android.material.R.attr.colorSurface))
                    }
                }
            }

            // One-tap convert: only when the MU series is in the user's list and has an AniList match.
            val aniId = item.matchedAniId
            val convertible = aniId != null && item.mu.listId in 0..4
            // INVISIBLE (not GONE) so the middle column always reserves the same width and the
            // cover columns line up whether or not a row has a convert button.
            holder.convertButton.visibility = if (convertible) View.VISIBLE else View.INVISIBLE
            holder.convertButton.setOnClickListener {
                if (aniId == null) return@setOnClickListener
                holder.convertButton.isEnabled = false
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        ani.dantotsu.connections.mangaupdates.convertMuToAnilist(
                            muSeriesId = item.mu.id,
                            muListId = item.mu.listId,
                            anilistId = aniId,
                            chapter = item.mu.userChapter,
                            volume = item.mu.userVolume,
                            addedAt = item.mu.addedAt,
                        )
                    }
                    if (ok) {
                        toast(getString(R.string.converted_to_anilist))
                        converted = true
                        val pos = holder.bindingAdapterPosition
                        if (pos != RecyclerView.NO_POSITION) {
                            items.removeAt(pos)
                            notifyItemRemoved(pos)
                        }
                    } else {
                        toast(getString(R.string.list_update_failed))
                        holder.convertButton.isEnabled = true
                    }
                }
            }
        }

        override fun getItemCount(): Int = list.size

        /** Opens the AniList quick-search sheet for a MangaUpdates entry with no auto-detected match. */
        private fun startQuickSearch(item: EquivalentItem, position: Int) {
            val candidates = buildQuickCandidates(item.mu)
            AniListQuickSearchDialogFragment
                .newInstance(
                    ArrayList(candidates),
                    type = if (isMuNovelType(item.mu.format)) AniListQuickSearchDialogFragment.TYPE_NOVEL
                    else AniListQuickSearchDialogFragment.TYPE_MANGA,
                )
                .show(supportFragmentManager, "equiv_row_quick_sheet_$position")
        }

    }
}
