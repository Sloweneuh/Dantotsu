package ani.dantotsu.media

import ani.dantotsu.settings.SectionCard
import ani.dantotsu.blurImage
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.mal.MALSearchItem
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

class MalSearchAdapter(
    private val results: List<MALSearchItem>,
    private val isAnime: Boolean,
    var type: Int = 0,
    private val onItemClick: (MALSearchItem, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> MediaLargeCardHolder(parent.context)
            else -> MediaCardHolder(parent.context)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = results[position]
        when (holder) {
            is MediaLargeCardHolder -> bindLarge(holder, item)
            is MediaCardHolder -> bindCompact(holder, item)
        }
    }

    private fun poster(item: MALSearchItem): String? =
        item.node.mainPicture?.large ?: item.node.mainPicture?.medium

    private fun statusLabel(item: MALSearchItem): String = when (item.node.status?.lowercase()) {
        "finished_airing", "finished" -> "FINISHED"
        "currently_airing", "currently_publishing" -> "RELEASING"
        "not_yet_aired", "not_yet_published" -> "UPCOMING"
        "on_hiatus", "on_hold" -> "ON HIATUS"
        "discontinued", "cancelled" -> "CANCELLED"
        null -> ""
        else -> item.node.status.replace('_', ' ').uppercase()
    }

    private fun loadImage(imageView: android.widget.ImageView, url: String?) {
        url ?: return
        Glide.with(imageView.context).load(url).transition(withCrossFade()).into(imageView)
    }

    private fun openInBrowser(item: MALSearchItem, view: View) {
        val kind = if (isAnime) "anime" else "manga"
        view.context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://myanimelist.net/$kind/${item.node.id}"))
        )
    }

    private fun bindCompact(h: MediaCardHolder, item: MALSearchItem) {
        h.show(
            MediaCardModel(
                cover = poster(item),
                coverTransition = mediaCoverTransitionName(item.node.id),
                title = item.node.title,
                // MAL's mean is already 0-10 — unlike Kitsu's 0-100 averageRating, no division needed.
                score = item.node.mean?.let { String.format("%.1f", it) },
                progress = null,
                total = "",
            ),
            onClick = { onItemClick(item, it ?: h.itemView) },
            onLongClick = { openInBrowser(item, h.itemView) },
            titleModes = TitleMode.MARQUEE to TitleMode.EXPANDED,
            coverLoader = CrossFadeCoverLoader,
        )
    }

    private fun bindLarge(h: MediaLargeCardHolder, item: MALSearchItem) {
        h.show(
            MediaLargeCardModel(
                cover = poster(item),
                coverTransition = mediaCoverTransitionName(item.node.id),
                banner = poster(item),
                title = item.node.title,
                score = item.node.mean?.let { String.format("%.1f", it) },
                status = statusLabel(item).takeIf { it.isNotBlank() },
                synopsis = item.node.synopsis?.takeIf { it.isNotBlank() }
                    ?.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY) }
                    ?: h.itemView.context.getString(R.string.no_description_available),
            ),
            onClick = { onItemClick(item, it ?: h.itemView) },
            onLongClick = { openInBrowser(item, h.itemView) },
            coverLoader = CrossFadeCoverLoader,
        )
    }

    override fun getItemCount(): Int = results.size
}
