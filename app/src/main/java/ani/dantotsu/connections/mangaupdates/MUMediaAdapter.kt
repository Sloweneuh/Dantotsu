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
import ani.dantotsu.databinding.ItemMediaLargeBinding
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

    inner class LargeViewHolder(val binding: ItemMediaLargeBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> LargeViewHolder(
                ItemMediaLargeBinding.inflate(LayoutInflater.from(parent.context), parent, false).withPressFeedback()
            )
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
            is LargeViewHolder -> bindLarge(holder.binding, item)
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

    private fun bindLarge(b: ItemMediaLargeBinding, item: MUMedia) {
        val detail = MUDetailsCache.get(item.id)
        val coverUrl = item.coverUrl ?: detail?.coverUrl
        if (coverUrl != null) {
            b.itemCompactImage.loadImage(coverUrl)
            // Its own name, so the cover flies back to this row and not the first one.
            ViewCompat.setTransitionName(b.itemCompactImage, mediaCoverTransitionName(item.id))
        } else {
            b.itemCompactImage.setImageResource(0)
        }
        // Outside the branch: with no cover yet, a recycled row must not keep the last one's.
        blurImage(b.itemCompactBanner, coverUrl)

        b.itemCompactTitle.text = item.title ?: ""
        b.itemCompactTitle.maxLines = 3

        b.itemCompactStatus.visibility = View.GONE
        // The same ongoing/hiatus dot an AniList row gets. MangaUpdates' list endpoint does not
        // carry a publication status, so it comes from the series record [MUDetailsCache] fetches
        // for the cover anyway; until that lands there is no dot, and the rebind it triggers puts
        // one there.
        val muStatus = MUDetailsCache.get(item.id)?.status
        val muReleasing = isReleasingStatus(muStatus)
        val muHiatus = isHiatusStatus(muStatus)
        b.itemCompactOngoing.visibility = if (muReleasing || muHiatus) View.VISIBLE else View.GONE
        b.itemCompactOngoing.getChildAt(0)?.setBackgroundResource(
            if (muHiatus) R.drawable.item_hiatus else R.drawable.item_ongoing
        )
        b.itemCompactType.visibility = View.GONE
        b.itemInfoButton.visibility = View.GONE
        b.itemCompactScoreBG.visibility = View.GONE
        b.itemCompactSourceBadge.visibility = View.GONE

        val rawDesc = detail?.description ?: ""
        val markwon = buildMarkwon(b.root.context, userInputContent = false)
        if (rawDesc.isBlank()) {
            b.itemCompactSynopsis.text = b.root.context.getString(R.string.no_description_available)
        } else {
            markwon.setMarkdown(b.itemCompactSynopsis, rawDesc)
        }
        b.itemCompactSynopsis.movementMethod = LinkMovementMethod.getInstance()
        b.itemCompactSynopsis.scrollTo(0, 0)
        b.itemCompactSynopsis.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        val rating = item.bayesianRating
        if (rating != null && rating > 0.0) {
            b.itemCompactScore.text = String.format("%.1f", rating)
            b.itemCompactScoreBG.visibility = View.VISIBLE
            b.itemCompactScoreBG.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
        }

        val userChapter = item.userChapter
        b.itemUserProgressLarge.text = userChapter?.toString() ?: "~"
        val latest = item.latestChapter
        val showLatest = latest != null && latest > 0 && (userChapter == null || latest > userChapter)
        b.itemCompactTotal.text = if (showLatest) latest.toString() else "~"
        b.itemTotal.text = " ${b.root.context.getString(R.string.chapter_plural)}"

        b.itemContainer.setOnClickListener {
            val intent = Intent(it.context, MUMediaDetailsActivity::class.java)
            intent.putExtra("muMedia", item as Serializable)
            intent.putExtra("transitionName", ViewCompat.getTransitionName(b.itemCompactImage))
            val activity = it.context as? androidx.fragment.app.FragmentActivity
            val options = if (activity != null) {
                ActivityOptionsCompat.makeSceneTransitionAnimation(
                    activity,
                    b.itemCompactImage,
                    ViewCompat.getTransitionName(b.itemCompactImage)!!
                ).toBundle()
            } else null
            it.context.startActivity(intent, options)
        }

        b.itemContainer.setOnLongClickListener { v ->
            val ctx = v.context
            val fm = (ctx as? androidx.fragment.app.FragmentActivity)?.supportFragmentManager
            if (fm != null && fm.findFragmentByTag("muListEditor") == null) {
                MUListEditorFragment.newInstance(item).show(fm, "muListEditor")
            }
            true
        }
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
internal fun openMuMedia(context: android.content.Context, item: MUMedia, cover: android.view.View?) {
    val name = cover?.let { ViewCompat.getTransitionName(it) }
    val intent = Intent(context, MUMediaDetailsActivity::class.java)
        .putExtra("muMedia", item as Serializable)
        .putExtra("transitionName", name)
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
