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
import ani.dantotsu.connections.mangabaka.MangaBakaApi
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

class MangaBakaSearchAdapter(
    private val results: List<MangaBakaApi.Series>,
    var type: Int = 0,
    private val onItemClick: (MangaBakaApi.Series, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> MediaLargeCardHolder(parent.context)
            else -> MediaCardHolder(parent.context)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val series = results[position]
        when (holder) {
            is MediaLargeCardHolder -> bindLarge(holder, series)
            is MediaCardHolder -> bindCompact(holder, series)
        }
    }

    private fun loadCover(imageView: android.widget.ImageView, series: MangaBakaApi.Series) {
        val thumb = series.cover?.thumbUrl() ?: return
        Glide.with(imageView.context)
            .load(thumb)
            .transition(withCrossFade())
            .into(imageView)
    }

    private fun openInBrowser(series: MangaBakaApi.Series, view: View) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://mangabaka.org/${series.id}"))
        view.context.startActivity(intent)
    }

    private fun bindCompact(h: MediaCardHolder, series: MangaBakaApi.Series) {
        h.show(
            MediaCardModel(
                cover = series.cover?.thumbUrl(),
                coverTransition = mediaCoverTransitionName(series.id),
                title = series.displayTitle() ?: "",
                score = null,
                // The View card left its progress line in place, empty.
                progress = "",
                total = "",
            ),
            onClick = { onItemClick(series, it ?: h.itemView) },
            onLongClick = { openInBrowser(series, h.itemView) },
            titleModes = TitleMode.MARQUEE to TitleMode.EXPANDED,
            coverLoader = CrossFadeCoverLoader,
        )
    }

    private fun bindLarge(h: MediaLargeCardHolder, series: MangaBakaApi.Series) {
        h.show(
            MediaLargeCardModel(
                cover = series.cover?.thumbUrl(),
                coverTransition = mediaCoverTransitionName(series.id),
                banner = series.cover?.thumbUrl(),
                title = series.displayTitle() ?: "",
                score = null,
                status = when (series.status?.lowercase()) {
                    "releasing" -> "ONGOING"
                    "completed" -> "COMPLETED"
                    "cancelled" -> "CANCELLED"
                    "hiatus" -> "HIATUS"
                    "upcoming" -> "UPCOMING"
                    else -> null
                },
                synopsis = series.description?.takeIf { it.isNotBlank() }
                    ?.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY) }
                    ?: h.itemView.context.getString(R.string.no_description_available),
            ),
            onClick = { onItemClick(series, it ?: h.itemView) },
            onLongClick = { openInBrowser(series, h.itemView) },
            coverLoader = CrossFadeCoverLoader,
        )
    }

    override fun getItemCount(): Int = results.size
}
