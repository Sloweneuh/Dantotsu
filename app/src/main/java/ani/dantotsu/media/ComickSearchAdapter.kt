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
import ani.dantotsu.connections.comick.ComickComic
import ani.dantotsu.connections.comick.displayTitle
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

/** The thumbnail cover URL comick.dev serves for a search result, or null if it has no cover. */
fun comickCoverUrl(comic: ComickComic): String? {
    val b2key = comic.md_covers?.firstOrNull()?.b2key ?: return null
    val lastDot = b2key.lastIndexOf('.')
    val thumbKey = if (lastDot > 0) b2key.substring(0, lastDot) + "-s" + b2key.substring(lastDot) else "$b2key-s"
    return "https://meo.comick.pictures/$thumbKey"
}

class ComickSearchAdapter(
    private val results: List<ComickComic>,
    var type: Int = 0,
    private val onItemClick: (ComickComic, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> MediaLargeCardHolder(parent.context)
            else -> MediaCardHolder(parent.context)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val comic = results[position]
        when (holder) {
            is MediaLargeCardHolder -> bindLarge(holder, comic)
            is MediaCardHolder -> bindCompact(holder, comic)
        }
    }

    private fun loadCover(imageView: android.widget.ImageView, comic: ComickComic) {
        val b2key = comic.md_covers?.firstOrNull()?.b2key
        val thumbUrl = comickCoverUrl(comic)
        if (b2key != null && thumbUrl != null) {
            Glide.with(imageView.context)
                .load(thumbUrl)
                .thumbnail(Glide.with(imageView.context).load("https://meo.comick.pictures/$b2key"))
                .transition(withCrossFade())
                .into(imageView)
        }
    }

    private fun openInBrowser(comic: ComickComic, view: View) {
        comic.slug?.let { slug ->
            // Anime entries live under /anime/; /comic/ 404s for them.
            val url = ani.dantotsu.connections.comick.ComickApi.webUrl(
                slug,
                if (comic.isAnime) ani.dantotsu.connections.comick.ComickApi.MEDIA_TYPE_ANIME
                else ani.dantotsu.connections.comick.ComickApi.MEDIA_TYPE_MANGA
            )
            view.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun bindCompact(h: MediaCardHolder, comic: ComickComic) {
        h.show(
            MediaCardModel(
                cover = comickCoverUrl(comic),
                coverTransition = mediaCoverTransitionName(comic.slug),
                title = comic.displayTitle() ?: "",
                score = null,
                // The View card left its progress line in place, empty.
                progress = "",
                total = "",
            ),
            onClick = { image ->
                comic.slug?.let { onItemClick(comic, image ?: h.itemView) }
                    ?: ani.dantotsu.toast(R.string.error_loading_data)
            },
            onLongClick = { openInBrowser(comic, h.itemView) },
            titleModes = TitleMode.MARQUEE to TitleMode.EXPANDED,
            coverLoader = { view, _ -> loadCover(view, comic) },
        )
    }

    private fun bindLarge(h: MediaLargeCardHolder, comic: ComickComic) {
        h.show(
            MediaLargeCardModel(
                cover = comickCoverUrl(comic),
                coverTransition = mediaCoverTransitionName(comic.slug),
                banner = comickCoverUrl(comic),
                title = comic.displayTitle() ?: "",
                score = null,
                status = when (comic.status) {
                    1 -> "ONGOING"
                    2 -> "COMPLETED"
                    3 -> "CANCELLED"
                    4 -> "HIATUS"
                    else -> null
                },
                synopsis = comic.desc?.takeIf { it.isNotBlank() }
                    ?.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY) }
                    ?: h.itemView.context.getString(R.string.no_description_available),
            ),
            onClick = {
                if (comic.slug != null) onItemClick(comic, it ?: h.itemView)
                else ani.dantotsu.toast(R.string.error_loading_data)
            },
            onLongClick = { openInBrowser(comic, h.itemView) },
            coverLoader = { view, _ -> loadCover(view, comic) },
        )
    }

    override fun getItemCount(): Int = results.size
}
