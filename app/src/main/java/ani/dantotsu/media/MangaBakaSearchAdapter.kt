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
import ani.dantotsu.databinding.ItemMediaLargeBinding
import ani.dantotsu.mediaCoverTransitionName
import ani.dantotsu.setSafeOnClickListener
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade

class MangaBakaSearchAdapter(
    private val results: List<MangaBakaApi.Series>,
    var type: Int = 0,
    private val onItemClick: (MangaBakaApi.Series, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    inner class LargeViewHolder(val binding: ItemMediaLargeBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int) = type

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            1 -> LargeViewHolder(
                ItemMediaLargeBinding.inflate(LayoutInflater.from(parent.context), parent, false).withPressFeedback()
            )
            else -> MediaCardHolder(parent.context)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val series = results[position]
        when (holder) {
            is LargeViewHolder -> bindLarge(holder.binding, series)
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

    private fun bindLarge(b: ItemMediaLargeBinding, series: MangaBakaApi.Series) {
        loadCover(b.itemCompactImage, series)
        ViewCompat.setTransitionName(b.itemCompactImage, mediaCoverTransitionName(series.id))
        blurImage(b.itemCompactBanner, series.cover?.thumbUrl())

        b.itemCompactTitle.text = series.displayTitle()
        b.itemCompactTitle.maxLines = 3

        b.itemCompactStatus.text = when (series.status?.lowercase()) {
            "releasing" -> "ONGOING"
            "completed" -> "COMPLETED"
            "cancelled" -> "CANCELLED"
            "hiatus" -> "HIATUS"
            "upcoming" -> "UPCOMING"
            else -> ""
        }
        b.itemCompactStatus.visibility =
            if (b.itemCompactStatus.text.isNotBlank()) View.VISIBLE else View.GONE

        val rawDesc = series.description ?: ""
        b.itemCompactSynopsis.text = if (rawDesc.isBlank()) {
            b.root.context.getString(R.string.no_description_available)
        } else {
            HtmlCompat.fromHtml(rawDesc, HtmlCompat.FROM_HTML_MODE_LEGACY)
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

        b.itemCompactScoreBG.visibility = View.GONE
        b.itemCompactOngoing.visibility = View.GONE
        b.itemCompactType.visibility = View.GONE
        b.itemInfoButton.visibility = View.GONE

        b.itemUserProgressLarge.visibility = View.GONE
        b.itemProgressSeparator.visibility = View.GONE
        b.itemCompactTotal.visibility = View.GONE
        b.itemTotal.visibility = View.GONE

        b.itemContainer.setSafeOnClickListener { onItemClick(series, b.itemCompactImage) }
        b.itemContainer.setOnLongClickListener { openInBrowser(series, b.root); true }
    }

    override fun getItemCount(): Int = results.size
}
