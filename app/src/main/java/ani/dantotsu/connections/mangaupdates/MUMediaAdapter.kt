package ani.dantotsu.connections.mangaupdates

import ani.dantotsu.blurImage
import ani.dantotsu.util.Logger
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.isHiatusStatus
import ani.dantotsu.connections.anilist.api.isReleasingStatus
import ani.dantotsu.buildMarkwon
import ani.dantotsu.loadImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.Serializable
import ani.dantotsu.media.withPressFeedback
import ani.dantotsu.mediaCoverTransitionName

class MUMediaAdapter(
    private val items: List<MUMedia>,
    private val matchParent: Boolean = false,
    var type: Int = 0
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> ani.dantotsu.media.MediaLargeCardHolder(parent.context)
            else -> ani.dantotsu.media.MediaCardHolder(parent.context, matchParent)
        }
    }

    override fun getItemCount(): Int = items.size

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        // Bulk prefetch for items already present when adapter is attached
        if (items.isNotEmpty()) prefetchAll()
    }

    private fun prefetchAll() {
        val ids = items.map { it.id }
        MUDetailsCache.prefetch(scope, ids) { id ->
            val pos = items.indexOfFirst { it.id == id }
            if (pos != -1) notifyItemChanged(pos)
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        scope.cancel()
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (MUDetailsCache.get(item.id) == null) {
            MUDetailsCache.prefetch(scope, listOf(item.id)) { id ->
                val pos = items.indexOfFirst { it.id == id }
                if (pos != -1) notifyItemChanged(pos)
            }
        }
        when (holder) {
            is ani.dantotsu.media.MediaLargeCardHolder -> bindLarge(holder, item)
            is ani.dantotsu.media.MediaCardHolder -> bindCompact(holder, item)
        }
    }

    private fun bindCompact(h: ani.dantotsu.media.MediaCardHolder, item: MUMedia) {
        h.show(
            muCompactCard(item),
            onClick = { image -> openMuMedia(h.itemView.context, item, image) },
            onLongClick = { openMuListEditor(h.itemView.context, item) },
        )
    }

    private fun bindLarge(h: ani.dantotsu.media.MediaLargeCardHolder, item: MUMedia) {
        val context = h.itemView.context
        val detail = MUDetailsCache.get(item.id)
        val coverUrl = item.coverUrl ?: detail?.coverUrl
        val rawDesc = detail?.description ?: ""
        val userChapter = item.userChapter
        val latest = item.latestChapter
        val showLatest = latest != null && latest > 0 && (userChapter == null || latest > userChapter)
        h.show(
            ani.dantotsu.media.MediaLargeCardModel(
                cover = coverUrl,
                // Its own name, so the cover flies back to this row and not the first one.
                coverTransition = mediaCoverTransitionName(item.id),
                banner = coverUrl,
                title = item.title ?: "",
                score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
                // The same ongoing/hiatus dot an AniList row gets. MangaUpdates' list endpoint does
                // not carry a publication status, so it comes from the series record
                // [MUDetailsCache] fetches for the cover anyway; until that lands there is no dot,
                // and the rebind it triggers puts one there.
                airing = ani.dantotsu.media.airingOf(detail?.status),
                synopsis = if (rawDesc.isBlank()) context.getString(R.string.no_description_available)
                else buildMarkwon(context, userInputContent = false).toMarkdown(rawDesc),
                progress = ani.dantotsu.media.LargeProgress(
                    userChapter?.toString() ?: "~",
                    if (showLatest) latest.toString() else "~",
                    " ${context.getString(R.string.chapter_plural)}",
                ),
            ),
            onClick = { image -> openMuMedia(h.itemView.context, item, image) },
            onLongClick = { openMuListEditor(h.itemView.context, item) },
        )
    }
}

/**
 * A MangaUpdates list entry as a compact card: the user's chapter, then the latest one when it's
 * ahead, the series' rating, and the MangaUpdates badge. MangaUpdates' list endpoint carries no
 * publication status, so the ongoing/hiatus dot comes from the series record [MUDetailsCache]
 * fetches for the cover anyway; until that lands there is no dot, and the rebind it triggers puts
 * one there.
 */
internal fun muCompactCard(item: MUMedia): ani.dantotsu.media.MediaCardModel {
    val details = MUDetailsCache.get(item.id)
    val userChapter = item.userChapter
    val latest = item.latestChapter
    val showLatest = latest != null && latest > 0 && (userChapter == null || latest > userChapter)
    return ani.dantotsu.media.MediaCardModel(
        cover = item.coverUrl ?: details?.coverUrl,
        // Its own name, so the cover flies back to this card and not the first one.
        coverTransition = mediaCoverTransitionName(item.id),
        title = item.title ?: "",
        score = item.bayesianRating?.takeIf { it > 0.0 }?.let { String.format("%.1f", it) },
        progress = userChapter?.toString() ?: "~",
        total = if (showLatest) " | $latest | ~" else " | ~",
        airing = when {
            isHiatusStatus(details?.status) -> ani.dantotsu.media.Airing.HIATUS
            isReleasingStatus(details?.status) -> ani.dantotsu.media.Airing.ONGOING
            else -> null
        },
        fromMangaUpdates = true,
    )
}

/** Opens [item]'s page, its cover flying there from [cover] when there is one. */
internal fun openMuMedia(
    context: android.content.Context,
    item: MUMedia,
    cover: android.view.View?,
    extras: (Intent) -> Unit = {},
) {
    val name = cover?.let { ViewCompat.getTransitionName(it) }
    val intent = Intent(context, MUMediaDetailsActivity::class.java)
        .putExtra("muMedia", item as Serializable)
        .putExtra("transitionName", name)
        .also(extras)
    val activity = context as? androidx.fragment.app.FragmentActivity
    val options = if (activity != null && cover != null && name != null) {
        ActivityOptionsCompat.makeSceneTransitionAnimation(activity, cover, name).toBundle()
    } else null
    context.startActivity(intent, options)
}

/** The MangaUpdates list editor for [item], unless one is already open. */
internal fun openMuListEditor(context: android.content.Context, item: MUMedia) {
    val fm = ((context as? androidx.fragment.app.FragmentActivity)
        ?: (ani.dantotsu.currActivity() as? androidx.fragment.app.FragmentActivity))?.supportFragmentManager
    if (fm != null && fm.findFragmentByTag("muListEditor") == null) {
        MUListEditorFragment.newInstance(item).show(fm, "muListEditor")
    }
}
