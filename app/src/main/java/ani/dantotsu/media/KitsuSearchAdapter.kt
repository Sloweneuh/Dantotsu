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
import ani.dantotsu.connections.kitsu.KitsuApi
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

fun kitsuPosterUrl(item: KitsuApi.Item): String? =
    item.media.posterImage?.medium ?: item.media.posterImage?.original ?: item.media.posterImage?.small

class KitsuSearchAdapter(
    private val results: List<KitsuApi.Item>,
    private val isAnime: Boolean,
    var type: Int = 0,
    private val onItemClick: (KitsuApi.Item, View) -> Unit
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

    private fun title(item: KitsuApi.Item): String =
        item.media.canonicalTitle
            ?: item.media.titles?.values?.firstOrNull { !it.isNullOrBlank() }
            ?: ""

    private fun poster(item: KitsuApi.Item): String? = kitsuPosterUrl(item)

    private fun cover(item: KitsuApi.Item): String? =
        item.media.coverImage?.original ?: item.media.coverImage?.medium ?: poster(item)

    private fun loadImage(imageView: android.widget.ImageView, url: String?) {
        url ?: return
        Glide.with(imageView.context).load(url).transition(withCrossFade()).into(imageView)
    }

    private fun openInBrowser(item: KitsuApi.Item, view: View) {
        val kind = if (isAnime) "anime" else "manga"
        view.context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("${KitsuApi.WEB_URL}/$kind/${item.media.slug ?: item.id}"))
        )
    }

    private fun bindCompact(h: MediaCardHolder, item: KitsuApi.Item) {
        h.show(
            MediaCardModel(
                cover = poster(item),
                coverTransition = mediaCoverTransitionName(item.id),
                title = title(item),
                score = item.media.averageRating?.toDoubleOrNull()?.let { String.format("%.1f", it / 10.0) },
                progress = null,
                total = "",
            ),
            onClick = { onItemClick(item, it ?: h.itemView) },
            onLongClick = { openInBrowser(item, h.itemView) },
            titleModes = TitleMode.MARQUEE to TitleMode.EXPANDED,
            coverLoader = CrossFadeCoverLoader,
        )
    }

    private fun bindLarge(h: MediaLargeCardHolder, item: KitsuApi.Item) {
        h.show(
            MediaLargeCardModel(
                cover = poster(item),
                coverTransition = mediaCoverTransitionName(item.id),
                banner = cover(item),
                title = title(item),
                score = item.media.averageRating?.toDoubleOrNull()?.let { String.format("%.1f", it / 10.0) },
                status = when (item.media.status?.lowercase()) {
                    "current" -> "RELEASING"
                    "finished" -> "FINISHED"
                    "tba" -> "TBA"
                    "unreleased" -> "UNRELEASED"
                    "upcoming" -> "UPCOMING"
                    else -> null
                },
                synopsis = (item.media.synopsis ?: item.media.description)?.takeIf { it.isNotBlank() }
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
