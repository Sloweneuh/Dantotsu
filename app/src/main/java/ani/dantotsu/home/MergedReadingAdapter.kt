package ani.dantotsu.home

import android.content.Intent
import ani.dantotsu.util.Logger
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.api.isHiatusStatus
import ani.dantotsu.connections.anilist.api.isReleasingStatus
import ani.dantotsu.connections.mangaupdates.MUListEditorFragment
import ani.dantotsu.connections.mangaupdates.MUMedia
import ani.dantotsu.connections.mangaupdates.MUMediaDetailsActivity
import ani.dantotsu.connections.mangaupdates.MUDetailsCache
import ani.dantotsu.currActivity
import ani.dantotsu.loadImage
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaListDialogSmallFragment
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.setSafeOnClickListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.Serializable

/**
 * A single adapter that renders both [Media] (Anilist) and [MUMedia] items in one merged
 * sorted list.  Items are expected to be pre-sorted by the caller.
 *
 * @param type 0 = compact grid, 1 = large list
 */
class MergedReadingAdapter(
    private var items: List<Any>,
    private val type: Int = 0,
    private val matchParent: Boolean = false
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /**
     * Replaces the backing list in place instead of the caller swapping in a whole new adapter.
     * Swapping adapters resets the RecyclerView's scroll position and detaches every ViewHolder —
     * if a background refresh lands that swap right as the user taps an item, the shared-element
     * transition ends up animating from the stale, now-detached view's last bounds instead of the
     * tapped item's actual on-screen position.
     */
    fun submitList(newItems: List<Any>) {
        // Diffed rather than notifyDataSetChanged: the list screen re-posts after each pass
        // (cache, network, favourites, MangaUpdates), each with fresh objects, and re-binding every
        // row each time made the whole list flash. Only rows whose shown content changed rebind.
        val oldKeys = items.map(::rowKey)
        val newKeys = newItems.map(::rowKey)
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldKeys.size
            override fun getNewListSize() = newKeys.size
            override fun areItemsTheSame(o: Int, n: Int) = oldKeys[o].first == newKeys[n].first
            override fun areContentsTheSame(o: Int, n: Int) = oldKeys[o] == newKeys[n]
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
        prefetchUncachedMuCovers()
    }

    /** A row's identity and what it shows: (source:id, displayed fields). */
    private fun rowKey(item: Any): Pair<String, Any?> = when (item) {
        is Media -> "ani:${item.id}" to listOf(
            item.userPreferredName, item.cover, item.userProgress, item.userScore,
            item.userStatus, item.isFav, item.meanScore, item.status,
        )
        // A data class: compares by every field it shows.
        is MUMedia -> "mu:${item.id}" to item
        else -> item.toString() to item
    }

    private fun prefetchUncachedMuCovers() {
        val muIds = items.filterIsInstance<MUMedia>().filter { it.coverUrl == null }.map { it.id }
        MUDetailsCache.prefetch(scope, muIds) { id ->
            val pos = items.indexOfFirst { it is MUMedia && it.id == id }
            if (pos != -1) notifyItemChanged(pos)
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        prefetchUncachedMuCovers()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        scope.cancel()
    }

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 1) {
            return ani.dantotsu.media.MediaLargeCardHolder(parent.context)
        } else {
            return ani.dantotsu.media.MediaCardHolder(parent.context, matchParent)
        }
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder is ani.dantotsu.media.MediaLargeCardHolder) {
            when (item) {
                is Media -> bindMediaLarge(holder, item)
                is MUMedia -> bindMuMediaLarge(holder, item)
            }
        } else {
            val h = holder as ani.dantotsu.media.MediaCardHolder
            when (item) {
                is Media -> bindMedia(h, item)
                is MUMedia -> h.show(
                    ani.dantotsu.connections.mangaupdates.muCompactCard(item),
                    onClick = { image ->
                        ani.dantotsu.connections.mangaupdates.openMuMedia(h.itemView.context, item, image)
                    },
                    onLongClick = {
                        ani.dantotsu.connections.mangaupdates.openMuListEditor(h.itemView.context, item)
                    },
                )
            }
        }
    }

    private fun bindMedia(h: ani.dantotsu.media.MediaCardHolder, media: Media) {
        val ctx = h.itemView.context
        h.show(
            ani.dantotsu.media.MediaCardModel(
                cover = media.cover,
                // Its own name, so the cover flies back to this card and not the first one.
                coverTransition = mediaCoverTransitionName(media.id),
                title = media.userPreferredName,
                score = ((if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore) / 10.0).toString(),
                userScored = media.userScore != 0,
                progress = (media.userProgress ?: "~").toString(),
                total = media.manga?.let { " | ${it.totalChapters ?: "~"}" } ?: "",
                typeLabel = media.relation?.let { "$it  " },
                typeIcon = if (media.manga != null) R.drawable.ic_round_import_contacts_24 else R.drawable.ic_round_movie_filter_24,
                airing = when {
                    isHiatusStatus(media.status) -> ani.dantotsu.media.Airing.HIATUS
                    isReleasingStatus(media.status) -> ani.dantotsu.media.Airing.ONGOING
                    else -> null
                },
            ),
            onClick = { image ->
                val activity = ctx as? FragmentActivity
                val transitionName = image?.let { ViewCompat.getTransitionName(it) }
                val options = if (activity != null && image != null && transitionName != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(activity, image, transitionName).toBundle()
                } else null
                ContextCompat.startActivity(
                    ctx,
                    Intent(ctx, MediaDetailsActivity::class.java)
                        .putExtra("media", media as Serializable)
                        .putExtra("transitionName", transitionName),
                    options
                )
            },
            onLongClick = {
                val activity = currActivity() as? FragmentActivity
                if (activity != null && activity.supportFragmentManager.findFragmentByTag("list") == null) {
                    MediaListDialogSmallFragment.newInstance(media)
                        .show(activity.supportFragmentManager, "list")
                }
            },
        )
    }

    private fun bindMediaLarge(h: ani.dantotsu.media.MediaLargeCardHolder, media: Media) {
        val ctx = h.itemView.context
        val progress = when {
            media.manga != null -> ani.dantotsu.media.LargeProgress(
                (media.userProgress ?: "~").toString(),
                (media.manga.totalChapters ?: "??").toString(),
                " " + ctx.getString(if ((media.manga.totalChapters ?: 0) != 1) R.string.chapter_plural else R.string.chapter_singular),
            )
            media.anime != null -> ani.dantotsu.media.LargeProgress(
                (media.userProgress ?: "~").toString(),
                (media.anime.totalEpisodes ?: "??").toString(),
                " " + ctx.getString(if ((media.anime.totalEpisodes ?: 0) != 1) R.string.episode_plural else R.string.episode_singular),
            )
            else -> ani.dantotsu.media.LargeProgress((media.userProgress ?: "~").toString(), "", "")
        }
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = media.cover,
                coverTransition = mediaCoverTransitionName(media.id),
                banner = media.banner ?: media.cover,
                title = media.userPreferredName,
                score = ((if (media.userScore == 0) (media.meanScore ?: 0) else media.userScore) / 10.0).toString(),
                userScored = media.userScore != 0,
                airing = ani.dantotsu.media.airingOf(media.status),
                status = media.status?.takeIf { it.isNotBlank() },
                synopsis = ani.dantotsu.media.htmlSynopsis(media.description)
                    ?: ctx.getString(R.string.no_description_available),
                progress = progress,
            ),
            onClick = { image -> ani.dantotsu.media.openMediaDetails(ctx, media, image) },
            onLongClick = { ani.dantotsu.media.openMediaListEditor(ctx, media) },
        )
    }

    private fun bindMuMediaLarge(h: ani.dantotsu.media.MediaLargeCardHolder, item: MUMedia) {
        val ctx = h.itemView.context
        val cached = MUDetailsCache.get(item.id)
        val coverUrl = item.coverUrl ?: cached?.coverUrl
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = coverUrl,
                coverTransition = mediaCoverTransitionName(item.id),
                banner = coverUrl,
                title = item.title ?: "",
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                // The same ongoing/hiatus dot an AniList row gets. MangaUpdates' list endpoint does
                // not carry a publication status, so it comes from the series record
                // [MUDetailsCache] fetches for the cover anyway; until that lands there is no dot,
                // and the rebind it triggers puts one there.
                airing = ani.dantotsu.media.airingOf(cached?.status),
                fromMangaUpdates = true,
                synopsis = ani.dantotsu.media.htmlSynopsis(cached?.description) ?: "",
                progress = ani.dantotsu.media.LargeProgress(
                    (item.userChapter ?: "~").toString(),
                    (item.latestChapter ?: "??").toString(),
                    " " + ctx.getString(R.string.chapter_plural),
                ),
            ),
            onClick = { image -> ani.dantotsu.connections.mangaupdates.openMuMedia(ctx, item, image) },
            onLongClick = { ani.dantotsu.connections.mangaupdates.openMuListEditor(ctx, item) },
        )
    }
}
